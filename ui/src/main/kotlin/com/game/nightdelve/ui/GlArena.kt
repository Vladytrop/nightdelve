package com.game.nightdelve.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.game.nightdelve.ui.render.GlScene
import com.game.nightdelve.ui.render.SceneState
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.concurrent.atomic.AtomicReference

/**
 * Мост между ареной и 3D-рендером.
 *
 * <p>Разделение обязанностей важное: поток GL отдаёт только пиксели, а
 * картинка Skia собирается здесь, в UI-потоке. Создание Skia-объектов в
 * чужом потоке роняло процесс нативно — без исключения и без лога.
 *
 * <p>Если 3D не поднялся (нет OpenGL, флаг `NIGHTDELVE_RENDER=2d`),
 * `frame` остаётся `null`, и арена рисует прежний плоский вид.
 */
internal class GlArena {

    /** Готовый кадр. `null` — 3D ещё не поднялся, показываем 2D. */
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set

    /** Причина, по которой 3D не работает. Состояние, чтобы экран её показал. */
    var error by mutableStateOf<String?>(null)
        private set

    private val pending = AtomicReference<FrameData?>(null)
    private var scene: GlScene? = null
    private var attempted = false

    // Размер приходит от layout раньше, чем поднимается GL: если потерять его,
    // рендер навсегда останется с нулевым кадром. Поэтому запоминаем.
    private var pendingWidth = 0
    private var pendingHeight = 0

    /** Поднимает рендер. Возвращает `true`, если кадр придёт. */
    fun start(): Boolean {
        if (attempted) return scene != null
        attempted = true

        if (System.getenv("NIGHTDELVE_RENDER") == "2d") {
            error = "3D отключён флагом NIGHTDELVE_RENDER=2d"
            return false
        }

        val created = GlScene(
            onFrame = { pixels, width, height, clock ->
                // Перезаписываем без очереди: старый кадр не нужен, а очередь
                // росла бы быстрее, чем Compose успевает рисовать.
                pending.set(FrameData(pixels, width, height, clock))
            },
            onFailure = { message ->
                error = message
                println("3D-рендер остановился: $message")
            },
        )
        val failure = created.start()
        if (failure != null) {
            error = failure
            println("3D-арена недоступна, остаётся 2D: $failure")
            return false
        }
        scene = created
        // Размер, пришедший до готовности GL, применяется сразу после старта.
        if (pendingWidth > 0 && pendingHeight > 0) {
            created.resize(pendingWidth, pendingHeight)
        }
        return true
    }

    /** Забирает готовые пиксели и собирает картинку. Только UI-поток. */
    fun publish() {
        val data = pending.getAndSet(null) ?: return
        frame = try {
            val image = Image.makeRaster(
                ImageInfo(data.width, data.height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE),
                data.pixels,
                data.width * 4,
            )
            image.toComposeImageBitmap()
        } catch (failure: Throwable) {
            error = "кадр не собрался: ${failure.message}"
            null
        }
    }

    fun request(state: SceneState) {
        scene?.request(state)
    }

    fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        pendingWidth = width
        pendingHeight = height
        scene?.resize(width, height)
    }

    fun dispose() {
        scene?.stop()
        scene = null
        frame = null
        pending.set(null)
    }

    private class FrameData(
        val pixels: ByteArray,
        val width: Int,
        val height: Int,
        val clock: Long,
    )
}
