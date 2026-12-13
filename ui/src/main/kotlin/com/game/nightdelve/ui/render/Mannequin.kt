package com.game.nightdelve.ui.render

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

/**
 * Меш в интерливенном виде: шесть float на вершину — позиция и нормаль.
 * Цвет задаётся юниформой при отрисовке, а не вершиной: деталей мало, и так
 * одну и ту же геометрию можно перекрашивать под стихию.
 */
internal class Mesh(val data: FloatArray) {
    val vertices: Int get() = data.size / 6
}

/** Сборщик треугольников: плоскости и боковины примитивов. */
private class Builder {
    private val out = ArrayList<Float>(2048)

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

    fun build(): Mesh = Mesh(out.toFloatArray())
}

/**
 * Примитивы фигур. Всё строится вокруг начала координат, ось Y — вверх,
 * потому что так проще вешать части на кости: смещение задаётся в кости,
 * а не в самой геометрии.
 */
internal object Prims {

    /** Усечённый конус по оси Y: им собраны корпус, конечности, клинок. */
    fun frustum(rBottom: Float, rTop: Float, height: Float, segments: Int = 12): Mesh {
        val b = Builder()
        val half = height / 2f
        val step = (Math.PI * 2 / segments).toFloat()

        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val x0 = cos(a0); val z0 = sin(a0)
            val x1 = cos(a1); val z1 = sin(a1)

            val p00 = Vector3f(x0 * rBottom, -half, z0 * rBottom)
            val p01 = Vector3f(x1 * rBottom, -half, z1 * rBottom)
            val p10 = Vector3f(x0 * rTop, half, z0 * rTop)
            val p11 = Vector3f(x1 * rTop, half, z1 * rTop)

            // Нормаль боковины: радиальная плюс наклон от разницы радиусов.
            val slope = (rBottom - rTop) / height.coerceAtLeast(0.0001f)
            val nx = (x0 + x1) / 2f
            val nz = (z0 + z1) / 2f
            val n = Vector3f(nx, slope, nz).normalize()

            b.quad(p00, p01, p11, p10, n)

            // Крышки: без них фигура на просвет выглядит полой трубкой.
            val bottomNormal = Vector3f(0f, -1f, 0f)
            b.tri(Vector3f(0f, -half, 0f), p01, p00, bottomNormal)
            val topNormal = Vector3f(0f, 1f, 0f)
            b.tri(Vector3f(0f, half, 0f), p10, p11, topNormal)
        }
        return b.build()
    }

    fun box(width: Float, height: Float, depth: Float): Mesh {
        val b = Builder()
        val x = width / 2f
        val y = height / 2f
        val z = depth / 2f

        fun face(
            a: Vector3f, b2: Vector3f, c: Vector3f, d: Vector3f,
            normal: Vector3f,
        ) = b.quad(a, b2, c, d, normal)

        face(
            Vector3f(-x, -y, z), Vector3f(x, -y, z), Vector3f(x, y, z), Vector3f(-x, y, z),
            Vector3f(0f, 0f, 1f),
        )
        face(
            Vector3f(x, -y, -z), Vector3f(-x, -y, -z), Vector3f(-x, y, -z), Vector3f(x, y, -z),
            Vector3f(0f, 0f, -1f),
        )
        face(
            Vector3f(x, -y, z), Vector3f(x, -y, -z), Vector3f(x, y, -z), Vector3f(x, y, z),
            Vector3f(1f, 0f, 0f),
        )
        face(
            Vector3f(-x, -y, -z), Vector3f(-x, -y, z), Vector3f(-x, y, z), Vector3f(-x, y, -z),
            Vector3f(-1f, 0f, 0f),
        )
        face(
            Vector3f(-x, y, z), Vector3f(x, y, z), Vector3f(x, y, -z), Vector3f(-x, y, -z),
            Vector3f(0f, 1f, 0f),
        )
        face(
            Vector3f(-x, -y, -z), Vector3f(x, -y, -z), Vector3f(x, -y, z), Vector3f(-x, -y, z),
            Vector3f(0f, -1f, 0f),
        )
        return b.build()
    }

    /** Шар низкой плотности: голова, ядро вихря, суставы. */
    fun sphere(radius: Float, segments: Int = 12, rings: Int = 8): Mesh {
        val b = Builder()
        val start = Math.PI.toFloat() / 2f
        val ringStep = Math.PI.toFloat() / rings
        val segStep = (Math.PI * 2 / segments).toFloat()

        fun point(ring: Int, seg: Int): Vector3f {
            val phi = start - ring * ringStep
            val theta = seg * segStep
            return Vector3f(
                radius * cos(phi) * cos(theta),
                radius * sin(phi),
                radius * cos(phi) * sin(theta),
            )
        }

        for (ring in 0 until rings) {
            for (seg in 0 until segments) {
                val p00 = point(ring, seg)
                val p01 = point(ring, seg + 1)
                val p10 = point(ring + 1, seg)
                val p11 = point(ring + 1, seg + 1)
                val n = Vector3f(p00).add(p01).add(p10).add(p11).normalize()
                b.quad(p00, p01, p11, p10, n)
            }
        }
        return b.build()
    }
}

/** Кость: смещение от родителя и поворот покоя. Индекс родителя `-1` — корень. */
internal class Bone(val parent: Int, val pivot: Vector3f)

internal class Skeleton(val bones: List<Bone>) {
    init {
        require(bones.firstOrNull()?.parent == -1) { "первая кость должна быть корнем" }
    }
}

/**
 * Часть тела: готовая геометрия, привязанная к кости.
 *
 * <p>`offset` и `rest` — в системе координат кости. Поворот `rest` нужен там,
 * где геометрию проще нарисовать вдоль Y, а положить поперёк: клинок, копьё,
 * щит.
 */
internal class Part(
    val mesh: Mesh,
    val bone: Int,
    val offset: Vector3f = Vector3f(),
    val rest: Quaternionf = Quaternionf(),
    val scale: Vector3f = Vector3f(1f, 1f, 1f),
    val kind: PartKind = PartKind.BODY,
)

/** Как с частью обращается шейдер: масса, сталь, золото, акцент стихии. */
internal enum class PartKind { BODY, CLOAK, METAL, GOLD, ACCENT }

/**
 * Фигура целиком: скелет и части. Один и тот же скелет переиспользуется
 * всеми позами удара, смерти и стойки.
 */
internal class Mannequin(
    val kind: FigureKind,
    val skeleton: Skeleton,
    val parts: List<Part>,
    /** Высота для камеры и тени: не у всех фигур она равна росту. */
    val height: Float,
)

/** Кто это: от вида зависит и поза, и характер удара. */
internal enum class FigureKind { HERO, CRAWLER, WARDEN, WISP }

/** Поворот кости: Euler в радианах, порядок XYZ. */
internal fun euler(x: Float = 0f, y: Float = 0f, z: Float = 0f): Quaternionf =
    Quaternionf().rotateXYZ(x, y, z)

/**
 * Мировые матрицы костей: от корня вниз, каждый поворот — в системе родителя.
 * Считается на кадр, поэтому никакого кэша: поза меняется каждый кадр.
 */
internal fun skeletonWorld(skeleton: Skeleton, pose: Array<Quaternionf>): Array<Matrix4f> {
    val world = arrayOfNulls<Matrix4f>(skeleton.bones.size)
    for (i in skeleton.bones.indices) {
        val bone = skeleton.bones[i]
        val local = Matrix4f()
            .translate(bone.pivot)
            .rotate(pose.getOrElse(i) { Quaternionf() })
        world[i] = if (bone.parent < 0) {
            local
        } else {
            Matrix4f(world[bone.parent]!!).mul(local)
        }
    }
    @Suppress("UNCHECKED_CAST")
    return world as Array<Matrix4f>
}

/** Сколько костей в скелете: по нему готовятся массивы поз. */
internal fun Skeleton.poseSize(): Int = bones.size
