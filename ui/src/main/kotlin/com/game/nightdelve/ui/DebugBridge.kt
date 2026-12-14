package com.game.nightdelve.ui

import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.awt.ComposeWindow
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Component
import java.awt.event.MouseEvent
import java.io.ByteArrayOutputStream
import java.awt.image.BufferedImage
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Локальный отладочный мост: HTTP на `127.0.0.1`, отдающий кадр окна и принимающий клики.
 *
 * <p>Нужен, чтобы смотреть на игру, когда окно закрыто другими окнами: кадр рисуется в память
 * через `captureContentToImage`, а клик отправляется прямо в компонент Compose — ни то, ни другое
 * не требует фокуса и не поднимает окно наверх. `PrintWindow` и `SetForegroundWindow` больше
 * не нужны: игра может спокойно висеть позади.
 *
 * <p>Включается только явно, чтобы не мешать обычному запуску:
 * `NIGHTDELVE_BRIDGE=47821` в окружении или `-Dnightdelve.bridge=47821` в JVM.
 */
internal class DebugBridge(private val window: ComposeWindow) {

    private var server: HttpServer? = null

    /** Размеры последнего клика: помогает сверять кадр и клиентскую область. */
    private var lastClickInfo = ""

    /** Поднимает мост, если он запрошен. Возвращает адрес для лога или `null`. */
    fun startIfRequested(): String? {
        val port = System.getProperty("nightdelve.bridge")?.toIntOrNull()
            ?: System.getenv("NIGHTDELVE_BRIDGE")?.toIntOrNull()
            ?: return null

        val http = try {
            HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)
        } catch (error: java.io.IOException) {
            // Порт занят (обычно висит прошлый экземпляр) — игра важнее моста.
            println("Отладочный мост не поднялся на $port: ${error.message}")
            return null
        }
        http.executor = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "nightdelve-bridge").apply { isDaemon = true }
        }
        http.createContext("/frame.png") { exchange -> respond(exchange, "image/png", frame()) }
        http.createContext("/click") { exchange -> respond(exchange, "text/plain", click(exchange)) }
        http.createContext("/health") { exchange -> respond(exchange, "text/plain", "ok".toByteArray()) }
        http.start()
        server = http
        return "http://127.0.0.1:$port/frame.png"
    }

    fun stop() {
        server?.stop(0)
        server = null
    }

    /** Кадр содержимого окна: без заголовка и без зависимости от перекрытий. */
    @OptIn(ComposeToolingApi::class)
    private fun frame(): ByteArray = onEdt {
        val image: BufferedImage = window.captureContentToImage()
            ?: throw IllegalStateException("window is not visible yet")
        pngBytes(image)
    }

    /** `?x=&y=` — координаты внутри содержимого окна, `&count=` — число кликов. */
    @OptIn(ComposeToolingApi::class)
    private fun click(exchange: HttpExchange): ByteArray {
        val query = parseQuery(exchange.requestURI.rawQuery)
        val x = query["x"]?.toIntOrNull() ?: return "bad x".toByteArray()
        val y = query["y"]?.toIntOrNull() ?: return "bad y".toByteArray()
        val count = query["count"]?.toIntOrNull()?.coerceIn(1, 5) ?: 1

        val ok = onEdt {
            val target = mouseTarget() ?: return@onEdt false
            // Координаты приходят из кадра, а кадр по размеру не совпадает с
            // клиентской областью: AWT ждёт логические пиксели, а снимок может
            // быть крупнее или мельче — причём по ширине и высоте по-разному.
            // Пересчитываем каждую ось отдельно, иначе нижние кнопки получают
            // клик выше цели (ширина совпадает, высота — нет).
            val image = window.captureContentToImage() ?: return@onEdt false
            val pane = window.contentPane
            lastClickInfo = "pane=${pane.width}x${pane.height} image=${image.width}x${image.height}"
            val logicalX = if (image.width > 0) {
                Math.round(x * pane.width.toFloat() / image.width)
            } else {
                x
            }
            val logicalY = if (image.height > 0) {
                Math.round(y * pane.height.toFloat() / image.height)
            } else {
                y
            }
            val point = SwingUtilities.convertPoint(pane, logicalX, logicalY, target)
            val now = System.currentTimeMillis()
            target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_MOVED, now, 0, point.x, point.y, 0, false))
            repeat(count) {
                target.dispatchEvent(
                    MouseEvent(target, MouseEvent.MOUSE_PRESSED, now, 0, point.x, point.y, 1, false, MouseEvent.BUTTON1),
                )
                target.dispatchEvent(
                    MouseEvent(target, MouseEvent.MOUSE_RELEASED, now, 0, point.x, point.y, 1, false, MouseEvent.BUTTON1),
                )
            }
            true
        }
        return (if (ok) "clicked $x,$y $lastClickInfo" else "no compose component").toByteArray()
    }

    /**
     * Компонент, на который Compose подписал обработчик мыши. Ищем по имени слушателя: сцена
     * вешает его на внутренний слой Skia, и других надёжных признаков снаружи нет.
     */
    private fun mouseTarget(): Component? {
        val queue = ArrayDeque<Component>()
        queue.add(window.contentPane)
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            if (component.mouseListeners.any { it.javaClass.name.contains("ComposeSceneMediator") }) {
                return component
            }
            if (component is java.awt.Container) {
                component.components?.forEach { queue.add(it) }
            }
        }
        return null
    }

    private fun parseQuery(raw: String?): Map<String, String> = raw
        ?.split('&')
        ?.mapNotNull { pair ->
            val cut = pair.indexOf('=')
            if (cut <= 0) null else pair.substring(0, cut) to pair.substring(cut + 1)
        }
        ?.toMap()
        .orEmpty()

    private fun respond(exchange: HttpExchange, type: String, body: ByteArray) {
        try {
            exchange.responseHeaders.add("Content-Type", type)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        } catch (error: Exception) {
            // Клиент мог отвалиться (таймаут curl) — молча закрываем, иначе спамим в лог.
            exchange.close()
        }
    }

    private fun <T> onEdt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var outcome: Result<T>? = null
        SwingUtilities.invokeAndWait { outcome = runCatching(block) }
        return outcome!!.getOrThrow()
    }
}

/** PNG в память: `ImageIO.write` требует поток, а нам нужны байты для HTTP-ответа. */
private fun pngBytes(image: BufferedImage): ByteArray {
    val out = ByteArrayOutputStream()
    ImageIO.write(image, "png", out)
    return out.toByteArray()
}
