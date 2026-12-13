package com.game.nightdelve.ui.render

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_RESIZABLE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwPollEvents
import org.lwjgl.glfw.GLFW.glfwSwapInterval
import org.lwjgl.glfw.GLFW.glfwTerminate
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.GL_BLEND
import org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT
import org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT
import org.lwjgl.opengl.GL11.GL_DEPTH_TEST
import org.lwjgl.opengl.GL11.GL_FLOAT
import org.lwjgl.opengl.GL11.GL_LEQUAL
import org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_ALPHA
import org.lwjgl.opengl.GL11.GL_SRC_ALPHA
import org.lwjgl.opengl.GL11.GL_TRIANGLES
import org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glBlendFunc
import org.lwjgl.opengl.GL11.glClear
import org.lwjgl.opengl.GL11.glClearColor
import org.lwjgl.opengl.GL11.glDeleteTextures
import org.lwjgl.opengl.GL11.glDepthFunc
import org.lwjgl.opengl.GL11.glDisable
import org.lwjgl.opengl.GL11.glDrawArrays
import org.lwjgl.opengl.GL11.glEnable
import org.lwjgl.opengl.GL11.glReadPixels
import org.lwjgl.opengl.GL11.glTexImage2D
import org.lwjgl.opengl.GL11.glTexParameteri
import org.lwjgl.opengl.GL11.glViewport
import org.lwjgl.opengl.GL11.GL_LINEAR
import org.lwjgl.opengl.GL11.GL_RGBA8
import org.lwjgl.opengl.GL11.GL_TEXTURE_2D
import org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER
import org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER
import org.lwjgl.opengl.GL11.GL_RGBA
import org.lwjgl.opengl.GL12.GL_BGRA
import org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER
import org.lwjgl.opengl.GL15.GL_STATIC_DRAW
import org.lwjgl.opengl.GL15.glBindBuffer
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glGenBuffers
import org.lwjgl.opengl.GL20.GL_COMPILE_STATUS
import org.lwjgl.opengl.GL20.GL_FRAGMENT_SHADER
import org.lwjgl.opengl.GL20.GL_LINK_STATUS
import org.lwjgl.opengl.GL20.GL_VERTEX_SHADER
import org.lwjgl.opengl.GL20.glAttachShader
import org.lwjgl.opengl.GL20.glCompileShader
import org.lwjgl.opengl.GL20.glCreateProgram
import org.lwjgl.opengl.GL20.glCreateShader
import org.lwjgl.opengl.GL20.glEnableVertexAttribArray
import org.lwjgl.opengl.GL20.glGetProgramInfoLog
import org.lwjgl.opengl.GL20.glGetProgrami
import org.lwjgl.opengl.GL20.glGetShaderInfoLog
import org.lwjgl.opengl.GL20.glGetShaderi
import org.lwjgl.opengl.GL20.glGetUniformLocation
import org.lwjgl.opengl.GL20.glLinkProgram
import org.lwjgl.opengl.GL20.glShaderSource
import org.lwjgl.opengl.GL20.glUniform1f
import org.lwjgl.opengl.GL20.glUniform3f
import org.lwjgl.opengl.GL20.glUniformMatrix3fv
import org.lwjgl.opengl.GL20.glUniformMatrix4fv
import org.lwjgl.opengl.GL20.glUseProgram
import org.lwjgl.opengl.GL20.glVertexAttribPointer
import org.lwjgl.opengl.GL30.GL_COLOR_ATTACHMENT0
import org.lwjgl.opengl.GL30.GL_DEPTH_ATTACHMENT
import org.lwjgl.opengl.GL30.GL_DEPTH_COMPONENT24
import org.lwjgl.opengl.GL30.GL_FRAMEBUFFER
import org.lwjgl.opengl.GL30.GL_FRAMEBUFFER_COMPLETE
import org.lwjgl.opengl.GL30.GL_RENDERBUFFER
import org.lwjgl.opengl.GL30.glBindFramebuffer
import org.lwjgl.opengl.GL30.glBindRenderbuffer
import org.lwjgl.opengl.GL30.glBindVertexArray
import org.lwjgl.opengl.GL30.glCheckFramebufferStatus
import org.lwjgl.opengl.GL30.glDeleteFramebuffers
import org.lwjgl.opengl.GL30.glDeleteRenderbuffers
import org.lwjgl.opengl.GL30.glFramebufferRenderbuffer
import org.lwjgl.opengl.GL30.glFramebufferTexture2D
import org.lwjgl.opengl.GL30.glGenFramebuffers
import org.lwjgl.opengl.GL30.glGenRenderbuffers
import org.lwjgl.opengl.GL30.glGenVertexArrays
import org.lwjgl.opengl.GL30.glRenderbufferStorage
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.tan

/**
 * Что показать на арене. Плоские значения: рендер не знает ни о Compose, ни о
 * правилах боя — он получает уже посчитанное состояние и номер стихии цветом.
 *
 * <p>`attackAt` — момент начала удара по часам арены; из него считается фаза.
 * `hitAt` — момент контакта: по нему делается остановка кадра.
 */
internal data class SceneState(
    val clock: Long,
    val enemyId: String,
    val heroRim: Int,
    val enemyRim: Int,
    val heroAccent: Int,
    val enemyAccent: Int,
    val heroMass: Int,
    val enemyMass: Int,
    val heroAttackAt: Long = 0L,
    val enemyAttackAt: Long = 0L,
    val heroDead: Boolean = false,
    val enemyDead: Boolean = false,
    val heroFlash: Float = 0f,
    val enemyFlash: Float = 0f,
    /** Скорость боя 1–4: клип удара делится, hit-stop не суммируется. */
    val speed: Int = 1,
    /** Момент гибели по часам арены; `0` — ещё жив или уже осел. */
    val heroDeadAt: Long = 0L,
    val enemyDeadAt: Long = 0L,
    /** Полоса фаз удара вместо боя: инструмент проверки (T108). */
    val poseStrip: Boolean = false,
    /** Полоса фаз падения вместо боя: инструмент проверки смерти (T101). */
    val deathStrip: Boolean = false,
    /** Лист всех фигур вместо боя: инструмент проверки моделей. */
    val figureStrip: Boolean = false,
    /** Какая фигура на листе: `""` — все, иначе `hero`, `crawler`, `warden`, `wisp`. */
    val figureFocus: String = "",
) {
    /** Состояние без удара: стойка. Нужно экранам и тестам, а не бою. */
    companion object
}

/**
 * Оффскрин-рендер арены в отдельном потоке.
 *
 * <p>Почему не GL-канва внутри Compose: числа урона, полосы HP и виньетка —
 * элементы Compose поверх арены. Тяжёлый AWT-компонент с GL пробивает слой и
 * оказывается над ними. Поэтому GL живёт в невидимом окне, рисует в
 * framebuffer и отдаёт готовый кадр как картинку.
 *
 * <p>Поток один: контекст GLFW привязан к потоку, и вся работа с GL — только
 * в нём. Наружу торчит `request(state)`, потокобезопасный.
 */
internal class GlScene(
    private val onFrame: (ByteArray, Int, Int, Long) -> Unit,
    private val onFailure: (String) -> Unit,
) {
    /** Последнее запрошенное состояние; читается потоком GL. */
    @Volatile
    private var state = SceneState(
        clock = 0L,
        enemyId = "",
        heroRim = 0,
        enemyRim = 0,
        heroAccent = 0,
        enemyAccent = 0,
        heroMass = 0,
        enemyMass = 0,
    )

    private val wantFrame = AtomicBoolean(false)
    private val running = AtomicBoolean(true)
    private val failure = AtomicReference<String?>(null)
    private val ready = CountDownLatch(1)

    @Volatile
    private var width = 0

    @Volatile
    private var height = 0

    private var thread: Thread? = null

    /** Ширина кадра: читается Compose-стороной для раскладки. */
    fun width(): Int = width

    fun height(): Int = height

    fun request(next: SceneState) {
        state = next
        wantFrame.set(true)
    }

    fun resize(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == width && h == height) return
        width = w
        height = h
        wantFrame.set(true)
    }

    /** Запускает поток и ждёт инициализации. Возвращает текст ошибки или `null`. */
    fun start(): String? {
        val worker = Thread({ runLoop() }, "nightdelve-gl")
        worker.isDaemon = true
        thread = worker
        worker.start()
        ready.await()
        return failure.get()
    }

    fun stop() {
        running.set(false)
        thread?.join(2000)
        thread = null
    }

    private fun runLoop() {
        var window = 0L
        try {
            if (!glfwInit()) {
                fail("GLFW не инициализировался: нет графической сессии")
                return
            }
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_RESIZABLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            window = glfwCreateWindow(1, 1, "nightdelve-gl", 0L, 0L)
            if (window == 0L) {
                fail("GLFW не создал окно: возможно, нет OpenGL 3.3")
                return
            }
            glfwMakeContextCurrent(window)
            glfwSwapInterval(0)
            GL.createCapabilities()
            ready.countDown()

            val renderer = Renderer()
            while (running.get()) {
                if (wantFrame.getAndSet(false)) {
                    renderFrame(renderer)
                } else {
                    Thread.sleep(2)
                }
                glfwPollEvents()
            }

            renderer.close()
        } catch (error: Throwable) {
            fail("3D-рендер упал: ${error.message}")
        } finally {
            if (window != 0L) glfwDestroyWindow(window)
            glfwTerminateQuietly()
        }
    }

    private fun renderFrame(renderer: Renderer) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val current = state
        val pixels = renderer.draw(w, h, current) ?: return
        // Картинку Skia создаём НЕ здесь: Skia-объекты обязаны рождаться в
        // UI-потоке. Этот поток отдаёт только пиксели.
        onFrame(pixels, w, h, current.clock)
    }

    private fun fail(message: String) {
        failure.compareAndSet(null, message)
        running.set(false)
        ready.countDown()
        onFailure(message)
    }

    private fun glfwTerminateQuietly() {
        runCatching { glfwTerminate() }
    }
}

/**
 * Вся GL-часть: программы, буферы фигур и кадр в память.
 *
 * <p>Живёт только в потоке `GlScene`: ни один метод не вызывается снаружи.
 */
private class Renderer {

    private val backdrop = Program(VERTEX_BACKDROP, FRAGMENT_BACKDROP)
    private val floor = Program(VERTEX_LIT, FRAGMENT_FLOOR)
    private val lit = Program(VERTEX_LIT, FRAGMENT_LIT)
    private val shadow = Program(VERTEX_SHADOW, FRAGMENT_SHADOW)

    private val backdropVao = glGenVertexArrays()
    private val shadowVao = shadowQuad()
    private val floorMesh = FloorMesh()
    private val figures: Map<Mannequin, List<GpuPart>> = buildParts()
    private val matrix = FloatArray(16)
    private val normalMat3 = org.joml.Matrix3f()
    private val normalMatArr = FloatArray(9)
    private val eyeArr = FloatArray(3)

    private var fbo = 0
    private var colorTex = 0
    private var depthRb = 0
    private var fboWidth = -1
    private var fboHeight = -1
    private var buffer: ByteBuffer? = null

    init {
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LEQUAL)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
    }

    fun draw(width: Int, height: Int, state: SceneState): ByteArray? {
        ensureFramebuffer(width, height)

        glBindFramebuffer(GL_FRAMEBUFFER, fbo)
        glViewport(0, 0, width, height)
        glClearColor(0.051f, 0.063f, 0.078f, 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)

        val aspect = width.toFloat() / height.toFloat()
        // Полосы шире боя: камера отходит, иначе крайние фигуры за кадром.
        val zoom = when {
            state.poseStrip -> 2.6f
            state.deathStrip -> 2.1f
            state.figureFocus.isNotEmpty() -> 0.62f
            state.figureStrip -> 1.6f
            else -> 1f
        }
        val viewProj = camera(aspect, zoom)

        // Задник: градиент комнаты, поверх него — пол и фигуры.
        glDisable(GL_DEPTH_TEST)
        backdrop.use()
        backdrop.vec3("uTop", Palette3d.background)
        backdrop.vec3("uBottom", Palette3d.surface)
        glBindVertexArray(backdropVao)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glEnable(GL_DEPTH_TEST)

        drawFloor(viewProj)

        if (state.poseStrip) {
            drawPoseStrip(state, viewProj)
            return readPixels(width, height)
        }
        if (state.deathStrip) {
            drawDeathStrip(state, viewProj)
            return readPixels(width, height)
        }
        if (state.figureStrip) {
            drawFigureStrip(state, viewProj)
            return readPixels(width, height)
        }

        val hero = Figures3d.hero()
        val enemy = Figures3d.enemy(state.enemyId)
        val heroFacing = Math.PI.toFloat()
        val enemyFacing = 0f
        val heroStep = lungeShift(state, state.heroAttackAt)
        val enemyStep = lungeShift(state, state.enemyAttackAt)

        // Контактная тень: без неё фигура висит над полом — самый заметный
        // признак «наклейки», даже когда тело объёмное.
        drawContactShadow(
            viewProj,
            Vector3f(HERO_X - heroStep, 0f, 0f), 0.65f, 0.55f, 0.60f,
        )
        drawContactShadow(
            viewProj,
            Vector3f(ENEMY_X + enemyStep, 0f, 0f), 0.95f, 0.65f, 0.66f,
        )

        drawFigure(
            hero, state, viewProj,
            base = Vector3f(HERO_X, 0f, 0f),
            // Герой смотрит в -X: в этом кадре -X — сторона врага. Без
            // разворота он замахивался и бил от противника.
            facing = heroFacing,
            lunge = heroStep,
            rim = Palette3d.fromArgb(state.heroRim),
            mass = Palette3d.fromArgb(state.heroMass),
            accent = Palette3d.fromArgb(state.heroAccent),
            attackAt = state.heroAttackAt,
            dead = state.heroDead,
            deadAt = state.heroDeadAt,
            flash = state.heroFlash,
            speed = state.speed,
        )
        drawFigure(
            enemy, state, viewProj,
            base = Vector3f(ENEMY_X, 0f, 0f),
            // Враг смотрит в +X — к герою: авторская поза уже направлена туда.
            facing = enemyFacing,
            lunge = enemyStep,
            rim = Palette3d.fromArgb(state.enemyRim),
            mass = Palette3d.fromArgb(state.enemyMass),
            accent = Palette3d.fromArgb(state.enemyAccent),
            attackAt = state.enemyAttackAt,
            dead = state.enemyDead,
            deadAt = state.enemyDeadAt,
            flash = state.enemyFlash,
            speed = state.speed,
        )

        return readPixels(width, height)
    }

    /**
     * Полоса фаз: одна и та же фигура на шести моментах удара. Нужна, чтобы
     * проверить замах, выпад, контакт и возврат по кадру, а не гоняясь за
     * анимацией через отладочный мост — бой кончается быстрее, чем снимается
     * скриншот.
     */
    private fun drawPoseStrip(state: SceneState, viewProj: Matrix4f) {
        val phases = listOf(0f, 0.18f, 0.40f, 0.55f, 0.70f, 0.88f)
        // Кадр шире боя, поэтому фигуры идут слева направо: +X на экране —
        // левая сторона, значит ряд начинается с большего X и шагает в минус.
        val start = 2.9f
        val step = -1.25f
        phases.forEachIndexed { index, phase ->
            val attackAt = state.clock
            val clock = attackAt + (AttackTiming.TOTAL_MS * phase).toLong()
            drawFigure(
                Figures3d.hero(),
                state.copy(clock = clock),
                viewProj,
                base = Vector3f(start + step * index, 0f, 0f),
                facing = 0f,
                rim = Palette3d.fromArgb(state.heroRim),
                mass = Palette3d.fromArgb(state.heroMass),
                accent = Palette3d.fromArgb(state.heroAccent),
                attackAt = attackAt,
                dead = false,
                flash = 0f,
            )
        }
    }

    /**
     * Полоса падения: одна фигура в пяти моментах смерти. Нужна по той же
     * причине, что полоса удара: на экране труп живёт полсекунды, и проверить
     * заваливание скриншотом из боя невозможно.
     */
    private fun drawDeathStrip(state: SceneState, viewProj: Matrix4f) {
        // Доли от 0 до 1: гибель, середина падения и осевшая фигура.
        val steps = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        // Два ряда достаточно: герой и ползун. Страж и вихрь проверяются в бою,
        // а четыре ряда в глубину сливаются — камера смотрит сверху.
        val deaths = listOf(Figures3d.hero(), Figures3d.enemy(""))

        val start = 2.6f
        val step = -1.3f
        deaths.forEachIndexed { row, mannequin ->
            val z = (row - 0.5f) * 2.6f
            steps.forEachIndexed { index, fraction ->
                val diedAt = state.clock - (900f * fraction).toLong()
                drawFigure(
                    mannequin,
                    state,
                    viewProj,
                    base = Vector3f(start + step * index, 0f, z),
                    facing = 0f,
                    rim = Palette3d.fromArgb(state.heroRim),
                    mass = Palette3d.fromArgb(state.heroMass),
                    accent = Palette3d.fromArgb(state.heroAccent),
                    attackAt = 0L,
                    dead = true,
                    flash = 0f,
                    deadAt = diedAt,
                    speed = 1,
                )
            }
        }
    }

    /**
     * Лист всех фигур в стойке: герой, ползун, страж и вихрь в одном кадре.
     * Нужен, чтобы сверить силуэты и материалы, не собирая бой под каждого
     * врага.
     */
    private fun drawFigureStrip(state: SceneState, viewProj: Matrix4f) {
        val focus = state.figureFocus.lowercase()
        val figures = if (focus.isEmpty()) Figures3d.all()
        else Figures3d.all().filter { it.kind.name.lowercase() == focus }
        if (figures.isEmpty()) return
        // Слева направо: +X на экране — левая сторона.
        val start = 2.1f
        val step = -1.40f
        // Одна фигура — крупно по центру: по общему листу мелкие детали
        // (проём капюшона, крепление лапы) не разобрать.
        val single = figures.size == 1
        figures.forEachIndexed { index, mannequin ->
            val hero = mannequin.kind == FigureKind.HERO
            val base = if (single) Vector3f(0f, 0f, 0f)
            else Vector3f(start + step * index, 0f, 0f)
            drawContactShadow(viewProj, Vector3f(base.x + 0.2f, 0f, 0.12f), 0.55f, 0.42f, 0.45f)
            drawFigure(
                mannequin,
                state,
                viewProj,
                base = base,
                // Разворот к зрителю: оружие в ближней руке, иначе оно за торсом.
                facing = Math.PI.toFloat(),
                rim = Palette3d.fromArgb(if (hero) state.heroRim else state.enemyRim),
                mass = Palette3d.fromArgb(if (hero) state.heroMass else state.enemyMass),
                accent = Palette3d.fromArgb(if (hero) state.heroAccent else state.enemyAccent),
                attackAt = 0L,
                dead = false,
                flash = 0f,
            )
        }
    }

    /**
     * Насколько фигура шагнула вперёд в текущем ударе, метры.
     *
     * <p>Считается по тем же часам, что и поза, поэтому шаг стоит на контакте
     * и возвращается вместе с клипом, а на 4× так же короток.
     */
    private fun lungeShift(state: SceneState, attackAt: Long): Float {
        if (attackAt <= 0L) return 0f
        val clock = AttackTiming.poseClock(state.clock, attackAt, state.speed)
        return AttackTiming.lunge(AttackTiming.phase(clock, attackAt, state.speed))
    }

    private fun drawFloor(viewProj: Matrix4f) {
        floor.use()
        viewProj.get(matrix)
        floor.mat4("uViewProj", matrix)
        floor.vec3("uBase", Palette3d.floorBase)
        floor.vec3("uFar", Palette3d.background)
        floor.vec3("uSpot", Palette3d.podium)
        glBindVertexArray(floorMesh.vao)
        glDrawArrays(GL_TRIANGLES, 0, floorMesh.vertices)
    }

    /** Мягкая тень под фигурой: эллипс на полу, смещённый против света. */
    private fun drawContactShadow(
        viewProj: Matrix4f,
        base: Vector3f,
        rx: Float,
        rz: Float,
        strength: Float,
    ) {
        shadow.use()
        viewProj.get(matrix)
        shadow.mat4("uViewProj", matrix)
        shadow.float("uStrength", strength)

        // Смещение против света: тень должна лежать там, куда свет не попадает.
        val model = Matrix4f()
            .translate(base.x + 0.22f, 0.004f, base.z + 0.12f)
            .scale(rx, 1f, rz)
        model.get(matrix)
        shadow.mat4("uModel", matrix)

        glBindVertexArray(shadowVao)
        glDrawArrays(GL_TRIANGLES, 0, 6)
    }

    /** Единичный квадрат на полу: из него масштабом делается эллипс тени. */
    private fun shadowQuad(): Int {
        val vao = glGenVertexArrays()
        val data = floatArrayOf(
            -1f, 0f, -1f, 0f, 1f, 0f,
            1f, 0f, -1f, 0f, 1f, 0f,
            1f, 0f, 1f, 0f, 1f, 0f,
            -1f, 0f, -1f, 0f, 1f, 0f,
            1f, 0f, 1f, 0f, 1f, 0f,
            -1f, 0f, 1f, 0f, 1f, 0f,
        )
        val vbo = glGenBuffers()
        glBindVertexArray(vao)
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0L)
        glEnableVertexAttribArray(0)
        glBindVertexArray(0)
        return vao
    }

    private fun drawFigure(
        mannequin: Mannequin,
        state: SceneState,
        viewProj: Matrix4f,
        base: Vector3f,
        facing: Float,
        rim: FloatArray,
        mass: FloatArray,
        accent: FloatArray,
        attackAt: Long,
        dead: Boolean,
        flash: Float,
        deadAt: Long = 0L,
        speed: Int = 1,
        lunge: Float = 0f,
    ) {
        val parts = figures[mannequin] ?: return
        val pose = poseFor(
            mannequin,
            AttackTiming.poseClock(state.clock, attackAt, speed),
            attackAt,
            dead,
            speed,
            deadAt,
        )
        val bones = skeletonWorld(mannequin.skeleton, pose)

        // Масса поднимается к кромке: в 2D тело было темнее светлой комнаты,
        // а 3D-комната почти чёрная, и та же масса сливалась с фоном. Подъём
        // даёт объём, но кромка всё равно остаётся самым ярким элементом.
        val bodyMass = Palette3d.mix(mass, rim, if (dead) 0.18f else 0.30f)

        lit.use()
        viewProj.get(matrix)
        lit.mat4("uViewProj", matrix)
        lit.vec3("uLightDir", Palette3d.lightDir)
        lit.vec3("uEye", eyeArr)
        lit.vec3("uRimColor", rim)
        lit.float("uRimStrength", if (dead) 0.15f else 0.85f)
        lit.float("uFlash", flash)

        for (part in parts) {
            val model = Matrix4f()
                .translate(base)
                .scale(FIGURE_SCALE)
                .rotateY(facing)

            // Шаг удара: смещение вдоль своей оси, то есть в сторону
            // противника. Без него выпад читается замахом на месте.
            if (lunge != 0f) model.translate(lunge, 0f, 0f)

            // Падение: наклон всей фигуры вокруг ступней. Опорная точка —
            // уровень пола, поэтому тело оседает, а не вращается в воздухе
            // вокруг таза. Ось X наклоняет фигуру в глубину кадра: наклон
            // вокруг Z валил бы её набок, поперёк арены.
            if (dead) {
                val tilt = -FALL_ANGLE * deathFall(state.clock, deadAt, speed)
                if (tilt != 0f) model.rotate(tilt, 1f, 0f, 0f)
            }

            model
                .mul(bones[part.bone])
                .translate(part.offset)
                .rotate(part.rest)
                .scale(part.scale)

            model.get(matrix)
            lit.mat4("uModel", matrix)

            // Нормали при неравномерном масштабе (плоский панцирь) считаются
            // обратной транспонированной матрицей, иначе свет врёт.
            model.normal(normalMat3)
            normalMat3.get(normalMatArr)
            lit.mat3("uNormalMat", normalMatArr)

            lit.vec3("uColor", Palette3d.material(part.kind, bodyMass, accent))
            // Блик только у металла: матовую массу он превращает в пластик.
            lit.float(
                "uSpec",
                when (part.kind) {
                    PartKind.METAL, PartKind.METAL_DARK, PartKind.GOLD -> 1f
                    else -> 0f
                },
            )
            glBindVertexArray(part.vao)
            glDrawArrays(GL_TRIANGLES, 0, part.vertices)
        }
    }

    private fun readPixels(width: Int, height: Int): ByteArray {
        val needed = width * height * 4
        // Буфер обязан быть не меньше кадра: GL пишет в него напрямую, и
        // маленький буфер после ресайза окна — порча памяти, а не исключение.
        val current = buffer
        val bytes = if (current == null || current.capacity() < needed) {
            ByteBuffer.allocateDirect(needed).also { buffer = it }
        } else {
            current.clear()
            current
        }
        glReadPixels(0, 0, width, height, GL_BGRA, GL_UNSIGNED_BYTE, bytes)
        val out = ByteArray(needed)
        bytes.get(out)
        flipRows(out, width, height)
        return out
    }

    /** GL отдаёт кадр снизу вверх, Skia ждёт сверху вниз. */
    private fun flipRows(pixels: ByteArray, width: Int, height: Int) {
        val row = width * 4
        val tmp = ByteArray(row)
        for (y in 0 until height / 2) {
            val top = y * row
            val bottom = (height - 1 - y) * row
            System.arraycopy(pixels, top, tmp, 0, row)
            System.arraycopy(pixels, bottom, pixels, top, row)
            System.arraycopy(tmp, 0, pixels, bottom, row)
        }
    }

    private fun ensureFramebuffer(width: Int, height: Int) {
        if (width == fboWidth && height == fboHeight) return
        releaseFramebuffer()

        fbo = glGenFramebuffers()
        glBindFramebuffer(GL_FRAMEBUFFER, fbo)

        colorTex = glGenTexturesCompat()
        glBindTexture(GL_TEXTURE_2D, colorTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex, 0)

        depthRb = glGenRenderbuffers()
        glBindRenderbuffer(GL_RENDERBUFFER, depthRb)
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, width, height)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depthRb)

        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
            "framebuffer не собран: ${glCheckFramebufferStatus(GL_FRAMEBUFFER)}"
        }
        width.let { fboWidth = it }
        height.let { fboHeight = it }
    }

    private fun releaseFramebuffer() {
        if (fbo != 0) glDeleteFramebuffers(fbo)
        if (colorTex != 0) glDeleteTextures(colorTex)
        if (depthRb != 0) glDeleteRenderbuffers(depthRb)
        fbo = 0
        colorTex = 0
        depthRb = 0
        fboWidth = -1
        fboHeight = -1
    }

    fun close() {
        releaseFramebuffer()
        buffer = null
    }

    private fun camera(aspect: Float, zoom: Float = 1f): Matrix4f {
        val fov = Math.toRadians(FOV_DEG).toFloat()
        // Дистанция подбирается по росту: при разной высоте арены фигуры
        // должны занимать одинаковую долю кадра, а не прыгать в масштабе.
        val distance = (FIGURE_HEIGHT * 1.35f) / (2f * tan(fov / 2f)) * zoom
        val yaw = Math.toRadians(14.0).toFloat()
        val eye = Vector3f(
            -kotlin.math.sin(yaw) * distance,
            distance * 0.42f + FIGURE_HEIGHT * 0.42f,
            -kotlin.math.cos(yaw) * distance,
        )
        EYE.set(eye)
        eyeArr[0] = eye.x
        eyeArr[1] = eye.y
        eyeArr[2] = eye.z
        val view = Matrix4f().lookAt(eye, LOOK_AT, Vector3f(0f, 1f, 0f))
        val proj = Matrix4f().perspective(fov, aspect, 0.1f, 100f)
        return proj.mul(view)
    }

    private fun glGenTexturesCompat(): Int {
        val ids = IntArray(1)
        org.lwjgl.opengl.GL11.glGenTextures(ids)
        return ids[0]
    }

    private fun buildParts(): Map<Mannequin, List<GpuPart>> {
        val out = LinkedHashMap<Mannequin, List<GpuPart>>()
        for (mannequin in listOf(
            Figures3d.hero(),
            Figures3d.enemy(""),
            Figures3d.enemy("frost-warden"),
            Figures3d.enemy("gale-wisp"),
        )) {
            if (out.containsKey(mannequin)) continue
            out[mannequin] = mannequin.parts.map { part ->
                GpuPart(part, upload(part.mesh), part.mesh.vertices)
            }
        }
        return out
    }

    private fun upload(mesh: Mesh): Int {
        val vao = glGenVertexArrays()
        val vbo = glGenBuffers()
        glBindVertexArray(vao)
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        glBufferData(GL_ARRAY_BUFFER, mesh.data, GL_STATIC_DRAW)
        val stride = 6 * 4
        glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, stride, 12L)
        glEnableVertexAttribArray(1)
        glBindVertexArray(0)
        return vao
    }

    private class GpuPart(val part: Part, val vao: Int, val vertices: Int) {
        val bone get() = part.bone
        val offset get() = part.offset
        val rest get() = part.rest
        val scale get() = part.scale
        val kind get() = part.kind
    }

    private class FloorMesh {
        val vao = glGenVertexArrays()
        val vertices: Int

        init {
            val half = 9f
            val data = floatArrayOf(
                -half, 0f, -half, 0f, 1f, 0f,
                half, 0f, -half, 0f, 1f, 0f,
                half, 0f, half, 0f, 1f, 0f,
                -half, 0f, -half, 0f, 1f, 0f,
                half, 0f, half, 0f, 1f, 0f,
                -half, 0f, half, 0f, 1f, 0f,
            )
            val vbo = glGenBuffers()
            glBindVertexArray(vao)
            glBindBuffer(GL_ARRAY_BUFFER, vbo)
            glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0L)
            glEnableVertexAttribArray(0)
            glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12L)
            glEnableVertexAttribArray(1)
            glBindVertexArray(0)
            vertices = 6
        }
    }

    companion object {
        private const val FOV_DEG = 30.0
        private const val FIGURE_HEIGHT = 1.75f

        /**
         * Общий масштаб фигур на арене.
         *
         * <p>Модели рисовались в полный человеческий рост, и на плане арены они
         * занимали кадр целиком: замах меча уходил за кромку экрана. Масштаб
         * задаётся здесь, а не в скелетах: клипы, тесты на пол и длины оружия
         * остаются в прежних единицах, а уменьшается вся фигура целиком.
         */
        private const val FIGURE_SCALE = 0.86f
        /**
         * Стороны как в 2D-арене: герой слева, враг справа. Камера смотрит
         * с отрицательного Z, поэтому левее на экране оказывается +X.
         * Стоят близко: клинок длиннее метра, на прежнем разбеге он не доставал.
         */
        private const val HERO_X = 1.00f
        private const val ENEMY_X = -1.00f
        /** Насколько фигура заваливается к концу падения, радианы. */
        private const val FALL_ANGLE = 1.35f

        private val LOOK_AT = Vector3f(0f, 0.62f, 0f)
        private val EYE = Vector3f()

        private const val VERTEX_LIT = """
            #version 330 core
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNrm;
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            uniform mat3 uNormalMat;
            out vec3 vNrm;
            out vec3 vWorld;
            void main() {
                vec4 world = uModel * vec4(aPos, 1.0);
                vWorld = world.xyz;
                vNrm = uNormalMat * aNrm;
                gl_Position = uViewProj * world;
            }
        """

        private const val FRAGMENT_LIT = """
            #version 330 core
            in vec3 vNrm;
            in vec3 vWorld;
            uniform vec3 uColor;
            uniform vec3 uLightDir;
            uniform vec3 uEye;
            uniform vec3 uRimColor;
            uniform float uRimStrength;
            uniform float uFlash;
            uniform float uSpec;
            out vec4 outColor;
            void main() {
                vec3 n = normalize(vNrm);
                float diffuse = max(dot(n, uLightDir), 0.0);
                // Полусфера: верх тела всегда чуть светлее низа, иначе тёмная
                // масса сливается в одно пятно и объём не читается.
                float ambient = 0.17 + 0.23 * (n.y * 0.5 + 0.5);
                // Экспозиция ниже единицы: при 1.15+ сталь упиралась в белый,
                // и фигура теряла и цвет, и объём — оставались плоские пятна.
                vec3 col = uColor * (ambient + diffuse * 0.92);
                vec3 view = normalize(uEye - vWorld);
                // Блик металла: без него доспех и клинок читаются тканью.
                vec3 halfDir = normalize(uLightDir + view);
                float spec = pow(max(dot(n, halfDir), 0.0), 48.0);
                col += vec3(0.92, 0.96, 1.0) * spec * uSpec * 0.95;
                float edge = pow(1.0 - max(dot(n, view), 0.0), 2.4);
                // Кромка живёт на освещённой стороне: это тот же свет, что в 2D.
                col += uRimColor * edge * uRimStrength * (0.30 + 0.55 * diffuse);
                col += uColor * uFlash * 0.55;
                // Мягкая граница: без неё светлые части выжигаются в пятно.
                col = col / (col + vec3(0.85)) * 1.55;
                outColor = vec4(col, 1.0);
            }
        """

        private const val VERTEX_BACKDROP = """
            #version 330 core
            out vec2 vUv;
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                vUv = p;
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_BACKDROP = """
            #version 330 core
            in vec2 vUv;
            uniform vec3 uTop;
            uniform vec3 uBottom;
            out vec4 outColor;
            void main() {
                outColor = vec4(mix(uTop, uBottom, vUv.y), 1.0);
            }
        """

        private const val VERTEX_SHADOW = """
            #version 330 core
            layout(location = 0) in vec3 aPos;
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            out vec2 vUv;
            void main() {
                vUv = aPos.xz;
                gl_Position = uViewProj * uModel * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SHADOW = """
            #version 330 core
            in vec2 vUv;
            uniform float uStrength;
            out vec4 outColor;
            void main() {
                float d = length(vUv);
                float alpha = exp(-d * d * 3.2) * uStrength;
                outColor = vec4(0.0, 0.0, 0.0, alpha);
            }
        """

        private const val FRAGMENT_FLOOR = """
            #version 330 core
            in vec3 vNrm;
            in vec3 vWorld;
            uniform vec3 uBase;
            uniform vec3 uFar;
            uniform vec3 uSpot;
            out vec4 outColor;
            void main() {
                float d = length(vWorld.xz);
                // Пятно света у ног: без него фигуры висят в пустоте.
                float spot = exp(-d * d * 0.16);
                float depth = clamp(1.0 - d * 0.09, 0.0, 1.0);
                vec3 col = mix(uFar, uBase, depth) + uSpot * spot * 0.75;
                outColor = vec4(col, 1.0);
            }
        """
    }
}

/** Программа шейдера с кэшем юниформ: поиск по имени в кадре дорог. */
private class Program(vertex: String, fragment: String) {
    private val id: Int
    private val uniforms = HashMap<String, Int>()

    init {
        val vs = compile(GL_VERTEX_SHADER, vertex)
        val fs = compile(GL_FRAGMENT_SHADER, fragment)
        id = glCreateProgram()
        glAttachShader(id, vs)
        glAttachShader(id, fs)
        glLinkProgram(id)
        check(glGetProgrami(id, GL_LINK_STATUS) != 0) {
            "шейдер не слинкован: ${glGetProgramInfoLog(id)}"
        }
    }

    fun use() = glUseProgram(id)

    fun mat4(name: String, values: FloatArray) =
        glUniformMatrix4fv(locate(name), false, values)

    fun mat3(name: String, values: FloatArray) =
        glUniformMatrix3fv(locate(name), false, values)

    fun vec3(name: String, value: FloatArray) =
        glUniform3f(locate(name), value[0], value[1], value[2])

    fun float(name: String, value: Float) = glUniform1f(locate(name), value)

    private fun locate(name: String): Int = uniforms.getOrPut(name) {
        glGetUniformLocation(id, name)
    }

    private fun compile(type: Int, source: String): Int {
        val shader = glCreateShader(type)
        glShaderSource(shader, source)
        glCompileShader(shader)
        check(glGetShaderi(shader, GL_COMPILE_STATUS) != 0) {
            "шейдер не собрался: ${glGetShaderInfoLog(shader)}"
        }
        return shader
    }
}
