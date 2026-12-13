package com.game.nightdelve.ui.render

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Скелет и части фигур.
 *
 * <p>Соглашение о координатах авторской позы: фигура стоит в начале координат,
 * растёт по `Y`, смотрит в `+X`, вбок — `Z`. Сторона, обращённая к зрителю,
 * задаётся поворотом всей фигуры при отрисовке, а не зеркалированием мешей.
 *
 * <p>Индексы костей 0, 1 и 2 у всех фигур означают одно и то же: корень
 * (таз или тело), корпус и голова. На этом держится общий клип смерти: он
 * кланяется и роняет голову, не зная, кто именно умирает.
 */

/** Кость: смещение от родителя и поворот покоя. Индекс родителя `-1` — корень. */
internal class Bone(val parent: Int, val pivot: Vector3f)

internal class Skeleton(val bones: List<Bone>) {
    init {
        require(bones.firstOrNull()?.parent == -1) { "первая кость должна быть корнем" }
        bones.forEachIndexed { index, bone ->
            require(bone.parent < index) { "родитель кости $index должен быть раньше неё" }
        }
    }

    /**
     * Смещение от сустава [parent] до сустава [child]. По нему строится
     * геометрия конечности: длина и направление берутся из скелета, поэтому
     * рука или лапа не может оторваться от сустава.
     */
    fun joint(parent: Int, child: Int): Vector3f {
        require(bones[child].parent == parent) {
            "кость $child не дочерняя к $parent"
        }
        return bones[child].pivot
    }

    /** Дочерние кости: нужны проверкам, что у каждой конечности есть цель. */
    fun children(parent: Int): List<Int> = bones.indices.filter { bones[it].parent == parent }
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
internal enum class PartKind { BODY, CLOAK, METAL, METAL_DARK, GOLD, IRON, ACCENT }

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

/** Мировая матрица кости в позе: по ней проверяют, куда ушла кисть. */
internal fun boneWorld(mannequin: Mannequin, bone: Int, pose: Array<Quaternionf>): Matrix4f =
    skeletonWorld(mannequin.skeleton, pose)[bone]

/**
 * Самая низкая точка фигуры в позе, в метрах от пола.
 *
 * <p>Нужна проверкам: ноги обязаны стоять на полу, а не висеть над ним и не
 * проваливаться сквозь. Считается по вершинам всех частей, а не по суставам:
 * у сапога и лапы есть толщина, и именно она касается пола. Позу передают
 * явно — в позе покоя меч висит вниз, и по ней о стойке ничего не понять.
 */
internal fun worldMinY(mannequin: Mannequin, pose: Array<Quaternionf>): Float {
    val bones = skeletonWorld(mannequin.skeleton, pose)
    var min = Float.MAX_VALUE
    for (part in mannequin.parts) {
        val model = Matrix4f(bones[part.bone])
            .translate(part.offset)
            .rotate(part.rest)
            .scale(part.scale)
        val data = part.mesh.data
        var i = 0
        while (i < data.size) {
            val y = model.transformPosition(Vector3f(data[i], data[i + 1], data[i + 2])).y
            if (y < min) min = y
            i += 6
        }
    }
    return min
}

/**
 * Самая высокая точка фигуры в позе покоя: по ней задаётся рост загруженной
 * из файла фигуры, у которой нет рукописной высоты.
 */
internal fun worldMaxY(mannequin: Mannequin): Float {
    val bones = skeletonWorld(mannequin.skeleton, Array(mannequin.skeleton.bones.size) { Quaternionf() })
    var max = -Float.MAX_VALUE
    for (part in mannequin.parts) {
        val model = Matrix4f(bones[part.bone])
            .translate(part.offset)
            .rotate(part.rest)
            .scale(part.scale)
        val data = part.mesh.data
        var i = 0
        while (i < data.size) {
            val y = model.transformPosition(Vector3f(data[i], data[i + 1], data[i + 2])).y
            if (y > max) max = y
            i += 6
        }
    }
    return max
}


/**
 * Поворот, который переводит `+Y` в направление [dir]. Нужен, чтобы повесить
 * трубку вдоль кости: геометрия рисуется вдоль `Y`, а лежит вдоль сустава.
 */
internal fun rotationY(dir: Vector3f): Quaternionf {
    val length = sqrt(dir.x * dir.x + dir.y * dir.y + dir.z * dir.z)
    if (length < 1e-6f) return Quaternionf()
    return Quaternionf().rotationTo(Vector3f(0f, 1f, 0f), Vector3f(dir).div(length))
}
