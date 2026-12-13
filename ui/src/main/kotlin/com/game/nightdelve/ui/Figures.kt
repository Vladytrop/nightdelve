package com.game.nightdelve.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Единственный источник света на арене. От него считаются градиент кромки и
 * смещение тени, поэтому они не могут разойтись между фигурами.
 */
internal val LIGHT = Offset(-1f, -1f)

/** Тёмная линия внутри массы: шов брони, борозда панциря, складка плаща. */
internal class Seam(val path: Path, val width: Float)

/**
 * Фигура в локальных единицах: 1 единица = 1 px при `scale = 1`, земля — `y = 0`,
 * фигура растёт вверх в отрицательные `y`. Начало координат — центр ступней.
 *
 * <p>`outline` — объединённый контур всех частей тела. Именно он получает кромку,
 * поэтому линия света идёт по внешнему краю фигуры и не рвётся на стыках.
 */
internal class Figure(
    val outline: Path,
    val details: List<Path> = emptyList(),
    val seams: List<Seam> = emptyList(),
    val accents: List<Path> = emptyList(),
    val gold: List<Path> = emptyList(),
    /**
     * Провалы внутри тела: проём капюшона, щели. Рисуются темнее массы —
     * это не грань, а место, куда свет не попадает.
     */
    val hollows: List<Path> = emptyList(),
    /** Высота центра ореола стихии в локальных единицах. */
    val glowY: Float = -60f,
    /** Вихрь крутит орбиты и искры — единственная фигура с живой анимацией. */
    val orbits: Boolean = false,
) {
    /**
     * Габариты контура: от них считаются градиент кромки и объём. Считаются
     * один раз — путь не меняется.
     */
    val bounds: Rect by lazy { outline.getBounds() }
}

private fun build(block: Path.() -> Unit): Path = Path().apply(block)

/** Капсула между двумя точками: то, чем раньше были `drawLine` с круглым концом. */
private fun capsule(a: Offset, b: Offset, r: Float): Path {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < 0.01f) return oval(a.x, a.y, r, r)
    val nx = -dy / len * r
    val ny = dx / len * r
    val angle = (atan2(dy, dx) * 180.0 / Math.PI).toFloat()
    val br = Rect(b.x - r, b.y - r, b.x + r, b.y + r)
    val ar = Rect(a.x - r, a.y - r, a.x + r, a.y + r)
    return build {
        moveTo(a.x + nx, a.y + ny)
        lineTo(b.x + nx, b.y + ny)
        arcTo(br, angle + 90f, -180f, false)
        lineTo(a.x - nx, a.y - ny)
        arcTo(ar, angle - 90f, -180f, false)
        close()
    }
}

private fun oval(cx: Float, cy: Float, rx: Float, ry: Float): Path =
    build { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }

private fun plate(l: Float, t: Float, r: Float, b: Float, corner: Float): Path =
    build { addRoundRect(RoundRect(Rect(l, t, r, b), CornerRadius(corner, corner))) }

private fun poly(vararg points: Float): Path = build {
    moveTo(points[0], points[1])
    var i = 2
    while (i < points.size) {
        lineTo(points[i], points[i + 1])
        i += 2
    }
    close()
}

private fun segment(x1: Float, y1: Float, x2: Float, y2: Float): Path =
    build { moveTo(x1, y1); lineTo(x2, y2) }

/** Объединение частей тела в один контур: считается один раз при загрузке. */
private fun union(vararg parts: Path): Path {
    var acc = parts[0]
    for (i in 1 until parts.size) acc = Path.combine(PathOperation.Union, acc, parts[i])
    return acc
}

/** Сужающийся к концу отросток: то, из чего собран шлейф вихря. */
private fun tendril(x0: Float, y0: Float, x1: Float, y1: Float, w0: Float, w1: Float, bend: Float): Path {
    val dx = x1 - x0
    val dy = y1 - y0
    val len = hypot(dx, dy)
    val nx = -dy / len
    val ny = dx / len
    val cx = (x0 + x1) / 2f + nx * bend
    val cy = (y0 + y1) / 2f + ny * bend
    return build {
        moveTo(x0 + nx * w0 / 2f, y0 + ny * w0 / 2f)
        quadraticTo(cx + nx * w1 / 2f, cy + ny * w1 / 2f, x1 + nx * w1 / 2f, y1 + ny * w1 / 2f)
        lineTo(x1 - nx * w1 / 2f, y1 - ny * w1 / 2f)
        quadraticTo(cx - nx * w1 / 2f, cy - ny * w1 / 2f, x0 - nx * w0 / 2f, y0 - ny * w0 / 2f)
        close()
    }
}

/** Все фигуры проекта. Пути строятся при первом обращении и дальше не меняются. */
internal object Figures {

    /** Герой: капюшон, плащ с рваным подолом, клинок в правой руке. */
    val delver: Figure by lazy {
        val headC = Offset(1f, -103f)
        val headR = 12f

        val hood = build {
            moveTo(headC.x - headR * 1.05f, headC.y + headR * 0.55f)
            quadraticTo(headC.x - headR * 1.2f, headC.y - headR * 0.8f, headC.x - headR * 0.9f, headC.y - headR * 1.1f)
            // Острый верх капюшона: без него голова читается шлемом.
            lineTo(headC.x - headR * 0.2f, headC.y - headR * 1.55f)
            lineTo(headC.x + headR * 0.55f, headC.y - headR * 1.15f)
            quadraticTo(headC.x + headR * 1.15f, headC.y - headR * 0.2f, headC.x + headR * 0.95f, headC.y + headR * 0.6f)
            lineTo(headC.x + headR * 0.2f, headC.y + headR * 0.95f)
            close()
        }

        val collar = oval(headC.x, -95f, 15f, 9f)

        val cloak = build {
            moveTo(-16f, -88f)
            quadraticTo(-21f, -62f, -27f, -44f)
            lineTo(-14f, -38f)
            lineTo(-2f, -46f)
            lineTo(12f, -37f)
            lineTo(26f, -45f)
            quadraticTo(20f, -64f, 16f, -88f)
            close()
        }

        val legs = arrayOf(
            capsule(Offset(-8f, -50f), Offset(-13f, -26f), 3.6f),
            capsule(Offset(-13f, -26f), Offset(-16f, -5f), 3.0f),
            capsule(Offset(8f, -50f), Offset(13f, -26f), 3.6f),
            capsule(Offset(13f, -26f), Offset(16f, -5f), 3.0f),
        )
        val feet = arrayOf(
            capsule(Offset(-20f, -4f), Offset(-9f, -4f), 2.8f),
            capsule(Offset(9f, -4f), Offset(20f, -4f), 2.8f),
        )
        val arm = arrayOf(
            capsule(Offset(12f, -83f), Offset(21f, -74f), 3.2f),
            capsule(Offset(21f, -74f), Offset(27f, -84f), 2.8f),
        )

        val outline = union(cloak, collar, hood, *legs, *feet, *arm)

        // Тень внутри капюшона: сужается книзу, как настоящий проём.
        val faceOpening = build {
            moveTo(headC.x - headR * 0.46f, headC.y - headR * 0.3f)
            quadraticTo(headC.x - headR * 0.5f, headC.y + headR * 0.42f, headC.x - headR * 0.1f, headC.y + headR * 0.5f)
            quadraticTo(headC.x + headR * 0.42f, headC.y + headR * 0.32f, headC.x + headR * 0.46f, headC.y - headR * 0.36f)
            quadraticTo(headC.x, headC.y - headR * 0.56f, headC.x - headR * 0.46f, headC.y - headR * 0.3f)
            close()
        }

        val lining = poly(
            -12f, -58f,
            -23f, -43f,
            -8f, -40f,
            2f, -45f,
            10f, -42f,
        )

        Figure(
            outline = outline,
            details = listOf(lining),
            hollows = listOf(faceOpening),
            seams = listOf(
                // Складки у подола: одна длинная диагональ через весь плащ
                // читалась случайной царапиной.
                Seam(segment(-14f, -62f, -18f, -45f), 2.4f),
                Seam(segment(14f, -60f, 18f, -44f), 2.2f),
            ),
            accents = listOf(
                capsule(Offset(headC.x + 1f, headC.y + 1f), Offset(headC.x + 5f, headC.y + 0.5f), 1.1f),
            ),
            gold = listOf(
                // Клинок сужается к острию: ровная капсула читалась палочкой.
                tendril(31f, -88f, 36.5f, -132f, 6.2f, 0.8f, 0f),
                // Гарда и рукоять.
                capsule(Offset(24.5f, -90f), Offset(39.5f, -87.5f), 1.9f),
                capsule(Offset(30.5f, -87f), Offset(26.5f, -76f), 1.9f),
                // Яблоко рукояти.
                oval(26f, -76f, 2.2f, 2.2f),
            ),
            glowY = -56f,
        )
    }

    /** Ползун: низкий, широкий, шесть лап и голова впереди. */
    val crawler: Figure by lazy {
        val shell = oval(6f, -36f, 46f, 20f)
        val head = oval(-45f, -28f, 11f, 11f)

        val legs = ArrayList<Path>(12)
        for (i in 0..2) {
            val spread = 12f + 13f * i
            val bend = 9f + 4f * i
            for (side in listOf(-1f, 1f)) {
                val attach = Offset(6f + side * spread * 0.55f, -32f)
                val knee = Offset(6f + side * (spread + bend), -17f)
                val foot = Offset(6f + side * (spread + bend * 0.35f), -1f)
                legs += capsule(attach, knee, 2.0f)
                legs += capsule(knee, foot, 1.5f)
            }
        }

        val mandibles = arrayOf(
            capsule(Offset(-51f, -23f), Offset(-58f, -15f), 1.7f),
            capsule(Offset(-48f, -22f), Offset(-53f, -11f), 1.5f),
        )

        val outline = union(shell, head, *legs.toTypedArray(), *mandibles)

        val seams = mutableListOf<Seam>()
        for (i in 0..2) {
            val x = 6f - 46f * 0.45f + 46f * 0.42f * i
            seams += Seam(segment(x, -50f, x - 2f, -22f), 2f)
        }
        seams += Seam(segment(-34f, -27f, -34f, -40f), 2f)

        Figure(
            outline = outline,
            seams = seams,
            gold = listOf(
                oval(-48f, -31f, 3.2f, 3.2f),
                oval(-41f, -29f, 2.1f, 2.1f),
            ),
            glowY = -32f,
        )
    }

    /** Страж: высокий, в пластинчатой броне, со щитом в сторону героя. */
    val warden: Figure by lazy {
        val bodyL = -23f
        val bodyR = 23f
        val chestTop = -96f
        val hipY = -42f

        val legs = arrayOf(
            capsule(Offset(-15f, -48f), Offset(-21f, -3f), 5.5f),
            capsule(Offset(15f, -48f), Offset(21f, -3f), 5.5f),
        )
        val feet = arrayOf(
            capsule(Offset(-30f, -5f), Offset(-12f, -5f), 3.4f),
            capsule(Offset(12f, -5f), Offset(30f, -5f), 3.4f),
        )
        val body = plate(bodyL, chestTop, bodyR, hipY + 6f, 11f)
        val pauldrons = arrayOf(
            oval(-22f, -92f, 12f, 11f),
            oval(22f, -92f, 12f, 11f),
        )
        val helm = poly(
            -12f, chestTop + 2f,
            -10f, -116f,
            0f, -122f,
            10f, -116f,
            12f, chestTop + 2f,
        )
        // Щит-башня: плоский верх и скруглённый низ, а не овал — овал читался обручем.
        // Прижат к телу: щит на отлёте читался отдельной коробкой рядом с фигурой.
        val shield = build {
            moveTo(-52f, -96f)
            lineTo(-24f, -96f)
            lineTo(-24f, -56f)
            quadraticTo(-38f, -34f, -52f, -56f)
            close()
        }
        val shieldArm = capsule(Offset(-20f, -84f), Offset(-26f, -78f), 4.2f)
        val spear = capsule(Offset(26f, 0f), Offset(31f, -118f), 1.8f)
        // Наконечник: короткий ромб, иначе читается иглой на древке.
        val blade = build {
            moveTo(29f, -114f)
            lineTo(31f, -136f)
            lineTo(33.2f, -114f)
            lineTo(31f, -108f)
            close()
        }

        val outline = union(*legs, *feet, body, *pauldrons, helm, shield, shieldArm, spear, blade)

        Figure(
            outline = outline,
            details = listOf(
                build {
                    addRoundRect(RoundRect(Rect(-10f, -104f, 5f, -99.5f), CornerRadius(2f, 2f)))
                },
            ),
            seams = listOf(
                Seam(segment(bodyL + 4f, -74f, bodyR - 4f, -74f), 2.5f),
                Seam(segment(-12f, -80f, 12f, -80f), 2f),
                Seam(segment(0f, -122f, 0f, -129f), 3.5f),
                // На щите — поперечная полоса и обод, а не кольцо.
                Seam(segment(-49f, -82f, -27f, -82f), 2.4f),
                Seam(segment(-38f, -90f, -38f, -46f), 2.2f),
            ),
            accents = listOf(oval(-6f, -101.5f, 2.2f, 2.2f)),
            gold = listOf(oval(-38f, -62f, 4f, 4f)),
            glowY = -72f,
        )
    }

    /** Вихрь: серп завихрения с ядром в просвете, а не голова с хвостом. */
    val wisp: Figure by lazy {
        val outer = oval(0f, -78f, 34f, 34f)
        val inner = oval(-9f, -86f, 24f, 24f)
        // Серп: толще снизу-справа, тоньше сверху-слева — как закрученный поток.
        val crescent = Path.combine(PathOperation.Difference, outer, inner)
        // Завиток уходит внутрь серпа, а не вниз: нисходящая струя читалась ногой.
        val curl = tendril(-18f, -52f, -34f, -74f, 16f, 2.5f, -16f)
        val wispA = tendril(26f, -98f, 44f, -112f, 7f, 1.4f, 6f)
        val wispB = tendril(32f, -66f, 48f, -56f, 6f, 1.2f, 4f)

        Figure(
            outline = union(crescent, curl, wispA, wispB),
            accents = listOf(
                // Ядро в просвете серпа: меньше и тише, иначе закрывает собою серп.
                oval(2f, -74f, 5.2f, 5.2f),
                oval(-8f, -84f, 1.8f, 1.8f),
            ),
            glowY = -78f,
            orbits = true,
        )
    }

    fun enemy(id: String): Figure = when (id) {
        "frost-warden" -> warden
        "gale-wisp" -> wisp
        else -> crawler
    }
}

/** Единичный вектор света: из него считаются и кромка, и смещение тени. */
private val LIGHT_UNIT: Offset by lazy {
    val len = hypot(LIGHT.x, LIGHT.y)
    Offset(LIGHT.x / len, LIGHT.y / len)
}

/**
 * Кромка двумя проходами. Широкий проход даёт мягкое ребро, узкий — горячее
 * ядро на освещённой стороне. Ось градиента идёт по габаритам фигуры: если
 * брать координаты «на глаз», у маленькой фигуры весь контур попадает в
 * светлую часть градиента и ребро светится ровным неоном.
 */
private fun rimWideBrush(bounds: Rect, color: Color, alpha: Float): Brush {
    val start = Offset(bounds.left, bounds.top)
    val end = Offset(bounds.right, bounds.bottom)
    return Brush.linearGradient(
        0f to lerp(color, Color.White, 0.30f).copy(alpha = alpha),
        0.16f to color.copy(alpha = alpha),
        0.52f to color.copy(alpha = alpha * 0.34f),
        1f to color.copy(alpha = alpha * 0.14f),
        start = start,
        end = end,
    )
}

private fun rimCoreBrush(bounds: Rect, color: Color, alpha: Float): Brush {
    val start = Offset(bounds.left, bounds.top)
    val end = Offset(bounds.right, bounds.bottom)
    return Brush.linearGradient(
        0f to lerp(color, Color.White, 0.62f).copy(alpha = alpha),
        0.26f to color.copy(alpha = alpha),
        0.66f to color.copy(alpha = alpha * 0.10f),
        1f to color.copy(alpha = 0f),
        start = start,
        end = end,
    )
}

/**
 * Объём внутри силуэта: контур служит маской, а свет ложится линейным
 * градиентом вдоль `LIGHT` — освещённая сторона светлее, теневая уходит в
 * черноту. Радиальный градиент из центра давал ровное пятно: на тонких лапах и
 * копье он не читался, и фигура выглядела полой обводкой.
 */
private fun DrawScope.drawVolume(outline: Path, bounds: Rect, mass: Color, rim: Color) {
    clipPath(outline) {
        drawRect(
            brush = Brush.linearGradient(
                // Светлая сторона поднимается к кромке лишь немного: если объём
                // довести до цвета комнаты, тело растворяется в фоне.
                0f to lerp(mass, rim, 0.10f),
                0.40f to mass,
                0.74f to lerp(mass, Color.Black, 0.40f),
                1f to lerp(mass, Color.Black, 0.75f),
                start = Offset(bounds.left, bounds.top),
                end = Offset(bounds.right, bounds.bottom),
            ),
        )
    }
}

/**
 * Рисует фигуру слоями: подложка, кромка, масса, объём, детали и ядро кромки.
 *
 * <p>Масса заливается поверх внутренней половины широкой обводки, поэтому
 * кромка остаётся снаружи контура; узкое яркое ядро идёт последним и садится
 * прямо на ребро.
 */
internal fun DrawScope.drawFigure(
    figure: Figure,
    base: Offset,
    scale: Float,
    rim: Color,
    mass: Color,
    accent: Color,
    flash: Float,
    dead: Boolean,
    clock: Long,
) {
    val rimAlpha = if (dead) 0.18f else 1f
    // Погибший не светлеет: он уходит в темноту, а не в фон комнаты.
    val bodyMass = if (dead) lerp(mass, Palette.void, 0.55f) else mass
    // Грань — едва светлее массы. Раньше детали рисовались темнее тела; на
    // почти чёрной массе это давало невидимые линии, и фигура читалась полой.
    // Сейчас грань выше массы, но ниже фона: она показывает изгиб, а не режет тело.
    val facet = lerp(bodyMass, rim, if (dead) 0.05f else 0.10f)
    val gold = if (dead) Palette.gold.copy(alpha = 0.3f) else Palette.gold
    // Толщина задаётся в экранных пикселях: фигура уже отмасштабирована, и
    // локальные единицы давали обводку в 7 px — «раскраску», а не ребро света.
    val px = 1f / scale
    val stroke = 4.4f * px
    val bounds = figure.bounds

    translate(base.x, base.y) {
        scale(scale, scale, pivot = Offset.Zero) {
            // Орбиты вихря идут позади массы: снаружи они видны, внутри — перекрыты.
            if (figure.orbits && !dead) drawWispOrbits(rim, clock, sparks = false, px = px)

            drawPath(
                figure.outline,
                Palette.void,
                style = Stroke(width = stroke + 2.2f * px, join = StrokeJoin.Round),
            )
            drawPath(
                figure.outline,
                brush = rimWideBrush(bounds, rim, rimAlpha),
                style = Stroke(width = stroke, join = StrokeJoin.Round),
            )
            if (flash > 0f) {
                drawPath(
                    figure.outline,
                    Color.White.copy(alpha = flash * 0.5f),
                    style = Stroke(width = stroke * (1f + flash), join = StrokeJoin.Round),
                )
            }
            drawPath(figure.outline, bodyMass)
            drawVolume(figure.outline, bounds, bodyMass, rim)

            figure.details.forEach { drawPath(it, facet.copy(alpha = 0.28f)) }
            figure.hollows.forEach { drawPath(it, Palette.void.copy(alpha = 0.85f)) }
            figure.seams.forEach { seam ->
                // Пол на 1.6 px: на маленькой арене шов не должен исчезнуть в массе.
                val width = seam.width.coerceAtLeast(1.4f) * px
                drawPath(seam.path, facet.copy(alpha = 0.20f), style = Stroke(width = width, cap = StrokeCap.Round))
            }
            figure.accents.forEach { drawPath(it, accent.copy(alpha = if (dead) 0.25f else 0.95f)) }
            figure.gold.forEach { drawPath(it, gold) }

            if (!dead) {
                drawPath(
                    figure.outline,
                    brush = rimCoreBrush(bounds, rim, 1f),
                    style = Stroke(width = stroke * 0.62f, join = StrokeJoin.Round),
                )
            }

            if (figure.orbits && !dead) drawWispOrbits(rim, clock, sparks = true, px = px)
        }
    }
}

/**
 * Орбиты и искры вихря. Рисуются двумя проходами: кольца — позади массы,
 * искры — поверх, иначе кольца режут фигуру поперёк и читаются как ремень.
 *
 * <p>`px` — размер экранного пикселя в локальных единицах: толщина колец
 * задаётся на экране, иначе на большой арене они выходят толще кромки.
 */
private fun DrawScope.drawWispOrbits(rim: Color, clock: Long, sparks: Boolean, px: Float) {
    if (sparks) {
        for (i in 0..2) {
            val a = clock / 640.0 + i * 2.1
            val r = 46f * (1.0f + 0.18f * i)
            drawCircle(
                rim.copy(alpha = 0.34f),
                3.2f * px,
                Offset((sin(a) * r).toFloat(), -74f + (cos(a) * r * 0.55f).toFloat()),
            )
        }
        return
    }

    for (ring in 0..1) {
        val dir = if (ring == 0) 1f else -1f
        val phase = (clock / 1000.0 * dir + ring * 1.7).toFloat()
        val rx = 26f * (1.55f + 0.16f * ring)
        val ry = 26f * (0.58f + 0.09f * ring)
        val orbit = Path()
        val steps = 26
        val span = 4.6f
        for (i in 0..steps) {
            val a = phase + span * i / steps
            val px0 = cos(a) * rx
            val py = -74f + sin(a) * ry
            if (i == 0) orbit.moveTo(px0, py) else orbit.lineTo(px0, py)
        }
        drawPath(
            orbit,
            rim.copy(alpha = 0.40f - 0.14f * ring),
            style = Stroke(width = (1.3f - 0.3f * ring) * px, cap = StrokeCap.Round),
        )
    }
}
