package com.game.nightdelve.ui.render

import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Меш в интерливенном виде: шесть float на вершину — позиция и нормаль.
 * Цвет задаётся юниформой при отрисовке, а не вершиной: деталей мало, и так
 * одну и ту же геометрию можно перекрашивать под стихию.
 */
internal class Mesh(val data: FloatArray) {
    val vertices: Int get() = data.size / 6

    /**
     * Крайние точки по осям. Нужны проверкам: по ним видно, что ноги стоят
     * на полу, а части не улетели от суставов.
     */
    fun minY(): Float = extents(1, min = true)

    fun maxY(): Float = extents(1, min = false)

    private fun extents(axis: Int, min: Boolean): Float {
        var value = if (min) Float.MAX_VALUE else -Float.MAX_VALUE
        var i = 0
        while (i < data.size) {
            val v = data[i + axis]
            value = if (min) kotlin.math.min(value, v) else kotlin.math.max(value, v)
            i += 6
        }
        return value
    }
}

/**
 * Сборщик треугольников. Нормаль либо задаётся (гладкая поверхность вращения),
 * либо считается из геометрии (плоские скаты, пластины): у плоской грани
 * аналитической нормали нет, а у сферы геометрическая даёт фасетки.
 */
internal class Builder {
    private val out = ArrayList<Float>(4096)

    fun tri(a: Vector3f, b: Vector3f, c: Vector3f, n: Vector3f) {
        for (v in arrayOf(a, b, c)) {
            out.add(v.x); out.add(v.y); out.add(v.z)
            out.add(n.x); out.add(n.y); out.add(n.z)
        }
    }

    fun quad(a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f, n: Vector3f) {
        tri(a, b, c, n)
        tri(a, c, d, n)
    }

    /** Плоская грань: нормаль из векторного произведения, чтобы скат не врал. */
    fun face(a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f) {
        val n = Vector3f(b).sub(a).cross(Vector3f(d).sub(a))
        if (n.lengthSquared() < 1e-12f) return
        n.normalize()
        quad(a, b, c, d, n)
    }

    /**
     * Четырёхугольник со своей нормалью в каждом углу: у тела вращения нормаль
     * зависит от угла, и общая нормаль грани дала бы фасетку на кромке.
     */
    fun quadV(
        a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f,
        na: Vector3f, nb: Vector3f, nc: Vector3f, nd: Vector3f,
    ) {
        vertex(a, na)
        vertex(b, nb)
        vertex(c, nc)
        vertex(a, na)
        vertex(c, nc)
        vertex(d, nd)
    }

    private fun vertex(p: Vector3f, n: Vector3f) {
        out.add(p.x); out.add(p.y); out.add(p.z)
        out.add(n.x); out.add(n.y); out.add(n.z)
    }

    fun build(): Mesh = Mesh(out.toFloatArray())
}

/**
 * Примитивы фигур. Всё строится вокруг начала координат, ось Y — вверх,
 * потому что так проще вешать части на кости: смещение задаётся в кости,
 * а не в самой геометрии.
 *
 * <p>Тело вращения — основной инструмент: им собраны корпус, конечности,
 * клинок, фляга плаща. Плоские коробки остались только там, где нужна
 * именно грань: накладки доспеха, подошвы, гарда.
 */
internal object Prims {

    /** Сколько сегментов по кругу по умолчанию: 16 граней уже не видно. */
    const val SEGMENTS = 16

    /**
     * Тело вращения по профилю `[радиус, высота]`. Профиль задаёт силуэт:
     * прямой участок — цилиндр, наклонный — конус, дуга — купол.
     *
     * <p>Нормали сглажены по кольцу: на 16 сегментах грань иначе заметна на
     * кромке, а кромка — самый яркий элемент фигуры.
     */
    fun lathe(profile: List<FloatArray>, segments: Int = SEGMENTS, caps: Boolean = true): Mesh {
        require(profile.size >= 2) { "профиль вращения короче двух точек" }
        val b = Builder()
        val step = (Math.PI * 2 / segments).toFloat()

        for (i in 0 until profile.size - 1) {
            val r0 = profile[i][0]
            val y0 = profile[i][1]
            val r1 = profile[i + 1][0]
            val y1 = profile[i + 1][1]
            val dr = r1 - r0
            val dy = y1 - y0
            val len = sqrt(dr * dr + dy * dy)
            if (len < 1e-6f) continue
            // Нормаль профиля: радиальная составляющая вдоль касательной.
            val nr = dy / len
            val ny = -dr / len

            for (s in 0 until segments) {
                val a0 = s * step
                val a1 = (s + 1) * step
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                val p00 = Vector3f(r0 * c0, y0, r0 * s0)
                val p01 = Vector3f(r0 * c1, y0, r0 * s1)
                val p11 = Vector3f(r1 * c1, y1, r1 * s1)
                val p10 = Vector3f(r1 * c0, y1, r1 * s0)
                val n00 = Vector3f(nr * c0, ny, nr * s0).normalize()
                val n01 = Vector3f(nr * c1, ny, nr * s1).normalize()
                val n11 = Vector3f(nr * c1, ny, nr * s1).normalize()
                val n10 = Vector3f(nr * c0, ny, nr * s0).normalize()
                b.quadV(p00, p01, p11, p10, n00, n01, n11, n10)
            }
        }

        if (caps) {
            val bottom = profile.first()
            if (bottom[0] > 1e-6f) {
                val n = Vector3f(0f, -1f, 0f)
                for (s in 0 until segments) {
                    val a0 = s * step
                    val a1 = (s + 1) * step
                    b.tri(
                        Vector3f(0f, bottom[1], 0f),
                        Vector3f(bottom[0] * cos(a1), bottom[1], bottom[0] * sin(a1)),
                        Vector3f(bottom[0] * cos(a0), bottom[1], bottom[0] * sin(a0)),
                        n,
                    )
                }
            }
            val top = profile.last()
            if (top[0] > 1e-6f) {
                val n = Vector3f(0f, 1f, 0f)
                for (s in 0 until segments) {
                    val a0 = s * step
                    val a1 = (s + 1) * step
                    b.tri(
                        Vector3f(0f, top[1], 0f),
                        Vector3f(top[0] * cos(a0), top[1], top[0] * sin(a0)),
                        Vector3f(top[0] * cos(a1), top[1], top[0] * sin(a1)),
                        n,
                    )
                }
            }
        }
        return b.build()
    }

    /** Усечённый конус по оси Y: клинки, копья, лапы. */
    fun frustum(rBottom: Float, rTop: Float, height: Float, segments: Int = SEGMENTS): Mesh =
        lathe(
            listOf(
                floatArrayOf(rBottom, -height / 2f),
                floatArrayOf(rTop, height / 2f),
            ),
            segments,
        )

    /**
     * Трубка единичного размера: радиус 1, высота 1 от -0.5 до +0.5.
     *
     * <p>Единичная нужна для костей: длина и толщина конечности берутся из
     * скелета и задаются масштабом части, поэтому часть не может «отстать»
     * от сустава. `taper` — радиус верхнего торца относительно нижнего.
     */
    fun tube(taper: Float = 1f, segments: Int = 12): Mesh = lathe(
        listOf(
            floatArrayOf(1f, -0.5f),
            floatArrayOf(taper, 0.5f),
        ),
        segments,
        caps = false,
    )

    /** Шар единичного радиуса: масштаб части задаёт размер, а не меш. */
    fun ball(segments: Int = SEGMENTS, rings: Int = 10): Mesh {        val profile = ArrayList<FloatArray>(rings + 1)
        for (ring in 0..rings) {
            val phi = Math.PI.toFloat() / 2f - Math.PI.toFloat() * ring / rings
            profile += floatArrayOf(cos(phi), sin(phi))
        }
        profile[0] = floatArrayOf(0f, 1f)
        profile[rings] = floatArrayOf(0f, -1f)
        return lathe(profile, segments, caps = false)
    }

    fun sphere(radius: Float, segments: Int = SEGMENTS, rings: Int = 10): Mesh =
        scale(ball(segments, rings), radius)

    /**
     * Купол на плоском основании: наплечник, наколенник. Половина шара давала
     * «мяч на плече», а купол повторяет форму сустава и читается бронёй.
     */
    fun dome(radius: Float, height: Float, segments: Int = SEGMENTS): Mesh = lathe(
        listOf(
            floatArrayOf(radius, 0f),
            floatArrayOf(radius * 0.96f, height * 0.42f),
            floatArrayOf(radius * 0.80f, height * 0.74f),
            floatArrayOf(radius * 0.50f, height * 0.94f),
            floatArrayOf(radius * 0.18f, height * 1.00f),
            floatArrayOf(0.01f, height * 1.01f),
        ),
        segments,
        caps = false,
    )

    /**
     * Капюшон: купол с вырезом под лицо. Вырез смотрит в `+X` — туда же, куда
     * смотрит авторская фигура.
     *
     * <p>Полный купол закрыл бы лицо и читался бы шлемом без проёма; именно
     * поэтому капюшон — не шар, а дуга с толщиной, и внутри видно тёмное лицо.
     */
    fun hood(
        radius: Float,
        height: Float,
        openHalf: Float = 0.78f,
        thickness: Float = 0.024f,
        segments: Int = 20,
    ): Mesh {
        val b = Builder()
        val profile = listOf(
            floatArrayOf(radius, 0f),
            floatArrayOf(radius * 1.04f, height * 0.30f),
            floatArrayOf(radius * 0.98f, height * 0.60f),
            floatArrayOf(radius * 0.76f, height * 0.85f),
            floatArrayOf(radius * 0.42f, height * 0.98f),
            floatArrayOf(radius * 0.12f, height * 1.02f),
        )
        val a0 = openHalf
        val a1 = (Math.PI * 2).toFloat() - openHalf
        val step = (a1 - a0) / segments

        fun p(r: Float, angle: Float, y: Float) = Vector3f(r * cos(angle), y, r * sin(angle))

        for (i in 0 until profile.size - 1) {
            val r0 = profile[i][0]
            val y0 = profile[i][1]
            val r1 = profile[i + 1][0]
            val y1 = profile[i + 1][1]
            val dr = r1 - r0
            val dy = y1 - y0
            val len = sqrt(dr * dr + dy * dy)
            if (len < 1e-6f) continue
            val nr = dy / len
            val ny = -dr / len

            for (s in 0 until segments) {
                val t0 = a0 + step * s
                val t1 = t0 + step
                val o00 = p(r0, t0, y0)
                val o01 = p(r0, t1, y0)
                val o11 = p(r1, t1, y1)
                val o10 = p(r1, t0, y1)
                val i00 = p(r0 - thickness, t0, y0)
                val i01 = p(r0 - thickness, t1, y0)
                val i11 = p(r1 - thickness, t1, y1)
                val i10 = p(r1 - thickness, t0, y1)

                val n00 = Vector3f(nr * cos(t0), ny, nr * sin(t0)).normalize()
                val n01 = Vector3f(nr * cos(t1), ny, nr * sin(t1)).normalize()
                val n11 = Vector3f(nr * cos(t1), ny, nr * sin(t1)).normalize()
                val n10 = Vector3f(nr * cos(t0), ny, nr * sin(t0)).normalize()

                b.quadV(o00, o01, o11, o10, n00, n01, n11, n10)
                // Внутренняя сторона — изнанка ткани, нормаль в обратную сторону.
                b.quadV(
                    i10, i11, i01, i00,
                    Vector3f(n10).negate(), Vector3f(n11).negate(),
                    Vector3f(n01).negate(), Vector3f(n00).negate(),
                )
                // Торцы разреза: без них капюшон на просвет — лист бумаги.
                if (s == 0) b.face(o00, i00, i10, o10)
                if (s == segments - 1) b.face(i01, o01, o11, i11)
                // Нижняя кромка: по ней проходит свет и виден объём ткани.
                if (i == 0) b.face(i00, o00, o01, i01)
            }
        }
        return b.build()
    }

    /**
     * Тор: обруч, кольцо вихря, обод щита. Профиль — окружность вокруг оси `Y`,
     * поэтому кольцо заглажено и на нём виден блик.
     */
    fun ring(radius: Float, tube: Float, segments: Int = SEGMENTS, steps: Int = 8): Mesh {
        val profile = ArrayList<FloatArray>(steps + 1)
        for (k in 0..steps) {
            val phi = (Math.PI * 2 * k / steps).toFloat()
            profile += floatArrayOf(radius + tube * cos(phi), tube * sin(phi))
        }
        return lathe(profile, segments, caps = false)
    }

    fun box(width: Float, height: Float, depth: Float): Mesh {
        val b = Builder()
        val x = width / 2f
        val y = height / 2f
        val z = depth / 2f

        // Грани считаются из геометрии: у коробки нормаль однозначна.
        b.face(
            Vector3f(-x, -y, z), Vector3f(x, -y, z), Vector3f(x, y, z), Vector3f(-x, y, z),
        )
        b.face(
            Vector3f(x, -y, -z), Vector3f(-x, -y, -z), Vector3f(-x, y, -z), Vector3f(x, y, -z),
        )
        b.face(
            Vector3f(x, -y, z), Vector3f(x, -y, -z), Vector3f(x, y, -z), Vector3f(x, y, z),
        )
        b.face(
            Vector3f(-x, -y, -z), Vector3f(-x, -y, z), Vector3f(-x, y, z), Vector3f(-x, y, -z),
        )
        b.face(
            Vector3f(-x, y, z), Vector3f(x, y, z), Vector3f(x, y, -z), Vector3f(-x, y, -z),
        )
        b.face(
            Vector3f(-x, -y, -z), Vector3f(x, -y, -z), Vector3f(x, -y, z), Vector3f(-x, -y, z),
        )
        return b.build()
    }

    /**
     * Сундук доспеха: коробка с разной шириной сверху и снизу. Прямая коробка
     * на рёбрах читается ящиком, а сужение книзу — торсом.
     */
    fun taperedBox(
        bottomWidth: Float,
        bottomDepth: Float,
        topWidth: Float,
        topDepth: Float,
        height: Float,
    ): Mesh {
        val b = Builder()
        val y = height / 2f
        val bw = bottomWidth / 2f
        val bd = bottomDepth / 2f
        val tw = topWidth / 2f
        val td = topDepth / 2f

        val b00 = Vector3f(-bw, -y, bd)
        val b10 = Vector3f(bw, -y, bd)
        val b11 = Vector3f(bw, -y, -bd)
        val b01 = Vector3f(-bw, -y, -bd)
        val t00 = Vector3f(-tw, y, td)
        val t10 = Vector3f(tw, y, td)
        val t11 = Vector3f(tw, y, -td)
        val t01 = Vector3f(-tw, y, -td)

        b.face(b00, b10, t10, t00)
        b.face(b10, b11, t11, t10)
        b.face(b11, b01, t01, t11)
        b.face(b01, b00, t00, t01)
        b.face(t00, t10, t11, t01)
        b.face(b11, b10, b00, b01)
        return b.build()
    }

    /**
     * Клинок: ромбическое сечение, сужение к острию.
     *
     * <p>Ромб выбран не из красоты: грань ловит блик под углом, и меч виден
     * даже когда стоит ребром к камере. Плоская полоса в тех же условиях
     * превращается в тёмную линию.
     */
    fun blade(
        length: Float,
        width: Float,
        thickness: Float,
        tipLength: Float = 0.18f,
        segments: Int = 3,
    ): Mesh {
        val b = Builder()
        val body = length - tipLength
        // Кольца сечения: у основания, к острию и сама точка.
        val rings = ArrayList<FloatArray>(segments + 2)
        for (i in 0..segments) {
            val t = i.toFloat() / segments
            rings += floatArrayOf(
                body * t,
                width * (1f - 0.18f * t) / 2f,
                thickness * (1f - 0.10f * t) / 2f,
            )
        }
        rings += floatArrayOf(length, 0.002f, 0.001f)

        fun ring(y: Float, w: Float, t: Float): Array<Vector3f> = arrayOf(
            Vector3f(t, y, 0f),
            Vector3f(0f, y, w),
            Vector3f(-t, y, 0f),
            Vector3f(0f, y, -w),
        )

        for (i in 0 until rings.size - 1) {
            val a = ring(rings[i][0], rings[i][1], rings[i][2])
            val c = ring(rings[i + 1][0], rings[i + 1][1], rings[i + 1][2])
            for (k in 0 until 4) {
                val k2 = (k + 1) % 4
                b.face(a[k], a[k2], c[k2], c[k])
            }
        }
        // Пятка клинка: без неё меч на просвет — полая трубка.
        val base = ring(0f, width / 2f, thickness / 2f)
        b.face(base[0], base[1], base[2], base[3])
        return b.build()
    }

    /**
     * Дуга плаща: выгнутая назад пластина с толщиной.
     *
     * <p>Плащ — не коробка: плоская пластина за спиной читается фанерой. Дуга
     * даёт силуэт ткани, а толщина — кромку, по которой проходит свет.
     */
    fun cape(
        yTop: Float,
        yBottom: Float,
        rTop: Float,
        rBottom: Float,
        halfAngle: Float,
        thickness: Float = 0.025f,
        segments: Int = 12,
    ): Mesh {
        val b = Builder()
        val a0 = Math.PI.toFloat() - halfAngle
        val a1 = Math.PI.toFloat() + halfAngle

        fun point(angle: Float, y: Float, r: Float) =
            Vector3f(r * cos(angle), y, r * sin(angle))

        for (i in 0 until segments) {
            val t0 = a0 + (a1 - a0) * i / segments
            val t1 = a0 + (a1 - a0) * (i + 1) / segments
            val o00 = point(t0, yTop, rTop)
            val o01 = point(t1, yTop, rTop)
            val o11 = point(t1, yBottom, rBottom)
            val o10 = point(t0, yBottom, rBottom)
            val i00 = point(t0, yTop, rTop - thickness)
            val i01 = point(t1, yTop, rTop - thickness)
            val i11 = point(t1, yBottom, rBottom - thickness)
            val i10 = point(t0, yBottom, rBottom - thickness)
            // Внешняя сторона смотрит наружу, внутренняя — в спину.
            b.face(o00, o01, o11, o10)
            b.face(i11, i01, i00, i10)
            // Торцы: без них плащ на просвет выглядит листом бумаги.
            b.face(i00, i01, o01, o00)
            b.face(o10, o11, i11, i10)
            b.face(i00, o00, o10, i10)
            if (i == segments - 1) b.face(o01, i01, i11, o11)
        }
        return b.build()
    }

    /**
     * Копьё одним куском: древко, упор, гранёный наконечник и пятка.
     *
     * <p>Одним мешем, а не тремя частями: наконечник обязан лежать на оси
     * древка, иначе при повороте руки он отстаёт от него и копьё «ломается».
     * Начало координат — точка хвата, поэтому пятка уходит вниз на `butt`,
     * а остриё — вверх на `length`.
     */
    fun spear(length: Float, butt: Float = 0.35f, shaftRadius: Float = 0.018f): Mesh {
        val tipStart = length - 0.30f
        return lathe(
            listOf(
                floatArrayOf(0.004f, -butt),
                floatArrayOf(shaftRadius * 0.9f, -butt + 0.02f),
                floatArrayOf(shaftRadius, -butt + 0.05f),
                floatArrayOf(shaftRadius, tipStart),
                floatArrayOf(shaftRadius * 2.8f, tipStart + 0.02f),
                floatArrayOf(shaftRadius * 3.2f, tipStart + 0.10f),
                floatArrayOf(shaftRadius * 1.6f, tipStart + 0.21f),
                floatArrayOf(0.003f, length),
            ),
            10,
        )
    }

    /** Толстая шайба: набедренники, накладки, кольца. */
    fun disc(radius: Float, thickness: Float, segments: Int = SEGMENTS): Mesh =
        lathe(
            listOf(
                floatArrayOf(radius * 0.82f, -thickness / 2f),
                floatArrayOf(radius, -thickness / 4f),
                floatArrayOf(radius, thickness / 4f),
                floatArrayOf(radius * 0.82f, thickness / 2f),
            ),
            segments,
        )

    private fun scale(mesh: Mesh, factor: Float): Mesh {
        val data = mesh.data.copyOf()
        var i = 0
        while (i < data.size) {
            data[i] *= factor
            data[i + 1] *= factor
            data[i + 2] *= factor
            i += 6
        }
        return Mesh(data)
    }
}
