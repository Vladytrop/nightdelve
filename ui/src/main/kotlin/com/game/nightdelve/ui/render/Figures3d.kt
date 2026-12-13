package com.game.nightdelve.ui.render

import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Фигуры для 3D-арены.
 *
 * <p>Авторская поза у всех одна: фигура стоит в начале координат, смотрит в
 * `+X`, растёт по `Y`, вбок — `Z`. Сторону, обращённую к противнику, задаёт
 * арена поворотом всей фигуры, поэтому зеркалить меши не нужно.
 *
 * <p>Пропорции в метрах. Оружие держится на кисти, а не парит рядом: рукоять
 * начинается в кулаке, клинок продолжает предплечье, поэтому меч видно вместе
 * с рукой, которая его держит.
 */

private const val PI = 3.1415927f

private fun v(x: Float, y: Float, z: Float) = Vector3f(x, y, z)

private fun part(
    mesh: Mesh,
    bone: Int,
    x: Float = 0f,
    y: Float = 0f,
    z: Float = 0f,
    kind: PartKind = PartKind.BODY,
    scale: Vector3f? = null,
    rest: Quaternionf = Quaternionf(),
) = Part(
    mesh = mesh,
    bone = bone,
    offset = v(x, y, z),
    rest = rest,
    scale = scale ?: Vector3f(1f, 1f, 1f),
    kind = kind,
)

/**
 * Конечность от сустава [bone] до сустава [to].
 *
 * <p>Длина и наклон берутся из скелета, а не задаются на глаз: трубка рисуется
 * вдоль `Y`, поворачивается на направление кости и растягивается на её длину.
 * Поэтому рука или лапа физически не может оторваться от сустава.
 */
private fun limb(
    mesh: Mesh,
    bone: Int,
    to: Vector3f,
    radius: Float,
    kind: PartKind = PartKind.BODY,
    from: Float = 0f,
    till: Float = 1f,
): Part {
    val dir = Vector3f(to)
    val length = dir.length().coerceAtLeast(1e-6f)
    val unit = Vector3f(dir).div(length)
    val middle = (from + till) / 2f
    return Part(
        mesh = mesh,
        bone = bone,
        offset = Vector3f(unit).mul(length * middle),
        rest = rotationY(dir),
        scale = v(radius, length * (till - from), radius),
        kind = kind,
    )
}

/** Шар в суставе: закрывает стык двух трубок, поэтому стык не видно. */
private fun ball(
    bone: Int,
    radius: Float,
    kind: PartKind = PartKind.BODY,
    at: Vector3f = Vector3f(),
    scale: Vector3f = Vector3f(1f, 1f, 1f),
) = Part(
    mesh = unitBall,
    bone = bone,
    offset = at,
    scale = v(radius * scale.x, radius * scale.y, radius * scale.z),
    kind = kind,
)

// Геометрия, общая для всех фигур: считается один раз, а не на каждый кадр.
private val unitBall = Prims.ball()
private val tubeEven = Prims.tube(1f, 12)

/** Сужается к концу: плечо, бедро, голень. */
private val tubeTaper = Prims.tube(0.78f, 12)

/**
 * Герой: странник в капюшоне, плащ и меч в правой руке.
 *
 * <p>Скелет из шестнадцати костей: руки с кистями и ноги с коленями. Кисть
 * нужна отдельно, потому что меч поворачивается в ней, а не вместе с предплечьем.
 */
internal object Hero {
    const val PELVIS = 0
    const val SPINE = 1
    const val HEAD = 2
    const val SHOULDER_R = 3
    const val ELBOW_R = 4
    const val WRIST_R = 5
    const val SHOULDER_L = 6
    const val ELBOW_L = 7
    const val WRIST_L = 8
    const val HIP_R = 9
    const val KNEE_R = 10
    const val ANKLE_R = 11
    const val HIP_L = 12
    const val KNEE_L = 13
    const val ANKLE_L = 14
    const val CAPE = 15

    val skeleton = Skeleton(
        listOf(
            Bone(-1, v(0f, 0.72f, 0f)),      // таз
            Bone(PELVIS, v(0f, 0.09f, 0f)),  // корпус
            Bone(SPINE, v(0f, 0.42f, 0f)),   // шея и голова
            Bone(SPINE, v(0f, 0.27f, 0.225f)),
            Bone(SHOULDER_R, v(0.03f, -0.21f, 0.01f)),
            Bone(ELBOW_R, v(0.02f, -0.18f, 0f)),
            Bone(SPINE, v(0f, 0.27f, -0.225f)),
            Bone(SHOULDER_L, v(0.03f, -0.21f, -0.01f)),
            Bone(ELBOW_L, v(0.02f, -0.18f, 0f)),
            Bone(PELVIS, v(0f, -0.03f, 0.115f)),
            Bone(HIP_R, v(0.02f, -0.32f, 0f)),
            Bone(KNEE_R, v(0f, -0.30f, 0f)),
            Bone(PELVIS, v(0f, -0.03f, -0.115f)),
            Bone(HIP_L, v(0.02f, -0.32f, 0f)),
            Bone(KNEE_L, v(0f, -0.30f, 0f)),
            Bone(SPINE, v(-0.06f, 0.27f, 0f)),
        ),
    )

    /**
     * Клинок и рукоять держатся вдоль предплечья: `rest` разворачивает меч так,
     * что его ось совпадает с осью руки. В покое рука согнута в локте, и меч
     * уходит вперёд на уровне пояса — его видно, а не только гарду у кулака.
     */
    private val alongForearm = euler(z = PI)
    private val bladeMesh = Prims.blade(length = 1.05f, width = 0.135f, thickness = 0.032f)
    private val gripMesh = Prims.frustum(0.021f, 0.024f, 0.18f, 10)
    private val guardMesh = Prims.box(0.26f, 0.05f, 0.075f)
    private val torsoMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.100f, -0.08f),
            floatArrayOf(0.122f, 0.04f),
            floatArrayOf(0.146f, 0.18f),
            floatArrayOf(0.152f, 0.28f),
            floatArrayOf(0.118f, 0.38f),
        ),
    )
    private val chestMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.104f, 0.06f),
            floatArrayOf(0.150f, 0.16f),
            floatArrayOf(0.156f, 0.26f),
            floatArrayOf(0.120f, 0.34f),
        ),
    )
    private val hipsMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.098f, -0.10f),
            floatArrayOf(0.116f, 0.00f),
            floatArrayOf(0.124f, 0.08f),
        ),
    )
    private val beltMesh = Prims.disc(1f, 0.055f, 16)
    private val buckleMesh = Prims.taperedBox(0.06f, 0.075f, 0.055f, 0.068f, 0.035f)
    private val bootMesh = Prims.taperedBox(0.23f, 0.13f, 0.19f, 0.11f, 0.10f)
    private val hipPlate = Prims.taperedBox(0.03f, 0.16f, 0.03f, 0.13f, 0.20f)

    /** Плащ выгнут назад: плоская пластина за спиной читается фанерой. */
    private val capeMesh = Prims.cape(
        yTop = 0.02f,
        yBottom = -0.95f,
        rTop = 0.185f,
        rBottom = 0.30f,
        halfAngle = 0.80f,
    )

    /**
     * Капюшон: конус с наклонённой вперёд вершиной, а не шар. Шар на голове
     * читается шлемом без лица, а конус даёт и силуэт, и проём под лицо.
     */
    private val hoodMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.020f, -0.13f),
            floatArrayOf(0.105f, -0.10f),
            floatArrayOf(0.152f, -0.02f),
            floatArrayOf(0.158f, 0.06f),
            floatArrayOf(0.128f, 0.14f),
            floatArrayOf(0.060f, 0.20f),
            floatArrayOf(0.010f, 0.225f),
        ),
    )

    val mannequin = Mannequin(
        kind = FigureKind.HERO,
        skeleton = skeleton,
        height = 1.85f,
        parts = listOf(
            // Торс телом вращения: коробка на рёбрах читается ящиком.
            part(torsoMesh, SPINE, scale = v(1f, 1f, 1.25f)),
            part(chestMesh, SPINE, x = 0.012f, kind = PartKind.METAL, scale = v(1f, 1f, 1.27f)),
            part(hipsMesh, PELVIS, y = 0.01f, kind = PartKind.CLOAK, scale = v(1f, 1f, 1.16f)),
            part(beltMesh, PELVIS, y = 0.02f, kind = PartKind.GOLD, scale = v(0.158f, 1f, 0.200f)),
            part(buckleMesh, PELVIS, x = 0.155f, y = 0.02f, z = 0f, kind = PartKind.GOLD),
            part(capeMesh, CAPE),
            // Голова: лицо в проёме капюшона, сверху — купол ткани.
            part(unitBall, HEAD, x = 0.055f, y = -0.02f, scale = v(0.075f, 0.092f, 0.075f)),
            part(hoodMesh, HEAD, x = 0.02f, y = 0.06f, kind = PartKind.CLOAK),
            // Плечи и руки.
            ball(SHOULDER_R, 0.105f, PartKind.METAL, scale = v(1f, 0.85f, 1.15f)),
            ball(SHOULDER_L, 0.105f, PartKind.METAL, scale = v(1f, 0.85f, 1.15f)),
            limb(tubeTaper, SHOULDER_R, skeleton.joint(SHOULDER_R, ELBOW_R), 0.052f),
            limb(tubeTaper, SHOULDER_L, skeleton.joint(SHOULDER_L, ELBOW_L), 0.052f),
            ball(ELBOW_R, 0.055f, PartKind.METAL),
            ball(ELBOW_L, 0.055f, PartKind.METAL),
            limb(tubeTaper, ELBOW_R, skeleton.joint(ELBOW_R, WRIST_R), 0.050f, PartKind.METAL, from = 0.12f),
            limb(tubeTaper, ELBOW_L, skeleton.joint(ELBOW_L, WRIST_L), 0.050f, PartKind.METAL, from = 0.12f),
            ball(WRIST_R, 0.052f, PartKind.BODY, at = v(0.02f, -0.02f, 0f)),
            ball(WRIST_L, 0.052f, PartKind.BODY, at = v(0.02f, -0.02f, 0f)),
            // Ноги: бедро, наголенник, сапог.
            limb(tubeTaper, HIP_R, skeleton.joint(HIP_R, KNEE_R), 0.080f),
            limb(tubeTaper, HIP_L, skeleton.joint(HIP_L, KNEE_L), 0.080f),
            ball(KNEE_R, 0.072f, PartKind.METAL),
            ball(KNEE_L, 0.072f, PartKind.METAL),
            limb(tubeTaper, KNEE_R, skeleton.joint(KNEE_R, ANKLE_R), 0.070f, PartKind.METAL, till = 0.92f),
            limb(tubeTaper, KNEE_L, skeleton.joint(KNEE_L, ANKLE_L), 0.070f, PartKind.METAL, till = 0.92f),
            part(bootMesh, ANKLE_R, x = 0.045f, y = -0.02f),
            part(bootMesh, ANKLE_L, x = 0.045f, y = -0.02f),
            part(hipPlate, HIP_R, x = 0.10f, y = -0.14f, kind = PartKind.METAL),
            part(hipPlate, HIP_L, x = 0.10f, y = -0.14f, kind = PartKind.METAL),
            // Меч: рукоять в кулаке, клинок продолжает кисть.
            part(gripMesh, WRIST_R, rest = alongForearm),
            ball(WRIST_R, 0.032f, PartKind.GOLD, at = v(0f, 0.105f, 0f)),
            part(guardMesh, WRIST_R, y = -0.10f, kind = PartKind.GOLD, rest = alongForearm),
            part(bladeMesh, WRIST_R, y = -0.11f, kind = PartKind.METAL, rest = alongForearm),
        ),
    )
}

/**
 * Ползун: панцирь на восьми лапах, голова с жвалами.
 *
 * <p>У каждой лапы три кости — бедро, голень и ступня. Бедро поднимается вверх
 * и вбок (у паука колено выше тела), голень уходит вниз, ступня ставится на
 * пол. Геометрия каждой кости тянется от сустава до сустава, поэтому лапы
 * прикреплены к телу и стоят на полу, а не висят рядом.
 */
internal object Crawler {
    const val BODY = 0
    const val NECK = 1
    const val HEAD = 2
    const val FIRST_LEG = 3

    /** Сколько лап: по четыре на сторону. */
    const val LEGS = 8

    /** Сколько костей на одну лапу: бедро, голень, ступня. */
    const val LEG_BONES = 3

    /** Пары лап: смещение вдоль тела; пара 0 — передняя. */
    private val pairs = listOf(0.24f, 0.07f, -0.10f, -0.27f)

    val skeleton: Skeleton = run {
        val bones = mutableListOf(
            Bone(-1, v(0f, 0.52f, 0f)),
            Bone(BODY, v(0.30f, 0f, 0f)),
            Bone(NECK, v(0.14f, -0.03f, 0f)),
        )
        for (x in pairs) {
            for (side in listOf(1f, -1f)) {
                val hip = bones.size
                bones += Bone(BODY, v(x, -0.05f, side * 0.14f))
                bones += Bone(hip, v(0f, 0.13f, side * 0.22f))
                bones += Bone(hip + 1, v(0f, -0.30f, side * 0.12f))
            }
        }
        Skeleton(bones)
    }

    private val carapace = Prims.ball(18, 12)
    private val shellRidge = Prims.disc(1f, 0.03f, 18)
    private val mandible = Prims.frustum(0.030f, 0.008f, 0.20f, 8)
    private val fang = Prims.frustum(0.012f, 0.004f, 0.12f, 6)
    private val eye = Prims.ball(8, 6)

    val mannequin: Mannequin = run {
        val parts = mutableListOf(
            // Панцирь: приплюснутый купол, второй сегмент к хвосту и гребень
            // по хребту. Гребень узкий: широкая накладка читалась тарелкой.
            part(carapace, BODY, x = 0.03f, y = 0.05f, scale = v(0.44f, 0.25f, 0.34f)),
            part(carapace, BODY, x = -0.30f, y = -0.01f, scale = v(0.27f, 0.19f, 0.24f)),
            part(shellRidge, BODY, x = 0.02f, y = 0.27f, kind = PartKind.METAL,
                scale = v(0.235f, 1f, 0.055f)),
            part(shellRidge, BODY, x = -0.30f, y = 0.165f, kind = PartKind.METAL,
                scale = v(0.145f, 1f, 0.045f)),
            // Голова с жвалами и глазами.
            part(unitBall, HEAD, x = 0.02f, y = 0.01f, scale = v(0.145f, 0.115f, 0.125f)),
            part(mandible, HEAD, x = 0.11f, y = -0.02f, z = 0.05f,
                rest = euler(z = -1.9f, y = 0.35f), kind = PartKind.METAL),
            part(mandible, HEAD, x = 0.11f, y = -0.02f, z = -0.05f,
                rest = euler(z = -1.9f, y = -0.35f), kind = PartKind.METAL),
            part(fang, HEAD, x = 0.15f, y = -0.06f, z = 0.03f,
                rest = euler(z = -2.1f), kind = PartKind.ACCENT),
            part(fang, HEAD, x = 0.15f, y = -0.06f, z = -0.03f,
                rest = euler(z = -2.1f), kind = PartKind.ACCENT),
            part(eye, HEAD, x = 0.12f, y = 0.05f, z = 0.05f, kind = PartKind.ACCENT,
                scale = v(0.022f, 0.022f, 0.022f)),
            part(eye, HEAD, x = 0.12f, y = 0.05f, z = -0.05f, kind = PartKind.ACCENT,
                scale = v(0.022f, 0.022f, 0.022f)),
            part(eye, HEAD, x = 0.13f, y = 0.03f, z = 0.02f, kind = PartKind.ACCENT,
                scale = v(0.014f, 0.014f, 0.014f)),
            part(eye, HEAD, x = 0.13f, y = 0.03f, z = -0.02f, kind = PartKind.ACCENT,
                scale = v(0.014f, 0.014f, 0.014f)),
        )

        for (leg in 0 until LEGS) {
            val bone = FIRST_LEG + leg * LEG_BONES
            val pair = leg / 2
            // Передние лапы ставятся вперёд, задние — назад: иначе ползун
            // читается существом на восьми одинаковых ходулях.
            val footX = if (pair < 2) 0.14f else -0.10f
            // Бедро толще голени, голень толще ступни: силуэт лапы читается.
            parts += limb(tubeTaper, bone, skeleton.joint(bone, bone + 1), 0.042f)
            parts += ball(bone + 1, 0.042f)
            parts += limb(tubeTaper, bone + 1, skeleton.joint(bone + 1, bone + 2), 0.030f)
            parts += ball(bone + 2, 0.030f, PartKind.METAL)
            parts += limb(tubeTaper, bone + 2, v(footX, -0.26f, 0f), 0.020f, PartKind.METAL)
            parts += part(
                Prims.box(0.10f, 0.032f, 0.05f),
                bone + 2,
                x = footX,
                y = -0.2825f,
            )
        }

        Mannequin(kind = FigureKind.CRAWLER, skeleton = skeleton, parts = parts, height = 0.80f)
    }
}

/**
 * Страж: пластинчатая броня, башенный щит слева, копьё справа.
 *
 * <p>Тяжёлая фигура строится слоями: корпус, поверх него нагрудник, поверх
 * нагрудника — наплечники и набедренники. Один слой брони читается голым
 * торсом, а слои дают тень по кромке и объём.
 */
internal object Warden {
    const val PELVIS = 0
    const val SPINE = 1
    const val HEAD = 2
    const val SHOULDER_R = 3
    const val ELBOW_R = 4
    const val WRIST_R = 5
    const val SHOULDER_L = 6
    const val ELBOW_L = 7
    const val WRIST_L = 8
    const val HIP_R = 9
    const val KNEE_R = 10
    const val ANKLE_R = 11
    const val HIP_L = 12
    const val KNEE_L = 13
    const val ANKLE_L = 14
    const val CAPE = 15

    val skeleton = Skeleton(
        listOf(
            Bone(-1, v(0f, 0.78f, 0f)),
            Bone(PELVIS, v(0f, 0.10f, 0f)),
            Bone(SPINE, v(0f, 0.44f, 0f)),
            Bone(SPINE, v(0f, 0.30f, 0.24f)),
            Bone(SHOULDER_R, v(0.05f, -0.24f, 0.03f)),
            Bone(ELBOW_R, v(0.04f, -0.20f, 0f)),
            Bone(SPINE, v(0f, 0.30f, -0.24f)),
            Bone(SHOULDER_L, v(0.05f, -0.24f, -0.03f)),
            Bone(ELBOW_L, v(0.04f, -0.20f, 0f)),
            Bone(PELVIS, v(0f, -0.05f, 0.125f)),
            Bone(HIP_R, v(0.02f, -0.34f, 0f)),
            Bone(KNEE_R, v(0f, -0.32f, 0f)),
            Bone(PELVIS, v(0f, -0.05f, -0.125f)),
            Bone(HIP_L, v(0.02f, -0.34f, 0f)),
            Bone(KNEE_L, v(0f, -0.32f, 0f)),
            Bone(SPINE, v(-0.09f, 0.30f, 0f)),
        ),
    )

    private val torsoMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.150f, -0.10f),
            floatArrayOf(0.180f, 0.04f),
            floatArrayOf(0.196f, 0.22f),
            floatArrayOf(0.170f, 0.36f),
            floatArrayOf(0.112f, 0.44f),
        ),
    )
    private val cuirassMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.132f, 0.08f),
            floatArrayOf(0.202f, 0.19f),
            floatArrayOf(0.206f, 0.29f),
            floatArrayOf(0.152f, 0.40f),
        ),
    )
    private val hipsMesh = Prims.lathe(
        listOf(
            floatArrayOf(0.140f, -0.12f),
            floatArrayOf(0.166f, 0.00f),
            floatArrayOf(0.174f, 0.09f),
        ),
    )
    private val helmMesh = Prims.ball(16, 10)
    private val crestMesh = Prims.taperedBox(0.024f, 0.06f, 0.012f, 0.18f, 0.24f)
    private val shieldMesh = Prims.taperedBox(0.06f, 0.46f, 0.05f, 0.52f, 0.84f)
    private val bossMesh = Prims.ball(12, 8)
    private val spearMesh = Prims.spear(length = 1.15f, shaftRadius = 0.019f)
    private val bootMesh = Prims.taperedBox(0.26f, 0.15f, 0.21f, 0.12f, 0.11f)
    private val hipPlate = Prims.taperedBox(0.035f, 0.19f, 0.035f, 0.15f, 0.24f)
    private val capeMesh = Prims.cape(
        yTop = 0f,
        yBottom = -1.05f,
        rTop = 0.24f,
        rBottom = 0.38f,
        halfAngle = 1.15f,
    )

    /** Копьё лежит вдоль предплечья: наконечник уходит вперёд, пятка — назад. */
    private val spearRest = euler(z = -0.9f)

    val mannequin = Mannequin(
        kind = FigureKind.WARDEN,
        skeleton = skeleton,
        height = 2.00f,
        parts = listOf(
            part(torsoMesh, SPINE, scale = v(1f, 1f, 1.22f)),
            part(cuirassMesh, SPINE, x = 0.015f, kind = PartKind.METAL, scale = v(1f, 1f, 1.26f)),
            part(hipsMesh, PELVIS, y = 0.01f, kind = PartKind.METAL, scale = v(1f, 1f, 1.08f)),
            part(Prims.disc(1f, 0.06f, 16), PELVIS, y = 0.02f, kind = PartKind.GOLD,
                scale = v(0.190f, 1f, 0.230f)),
            part(capeMesh, CAPE, kind = PartKind.CLOAK),
            // Шея и шлем: купол, гребень и козырёк.
            part(unitBall, HEAD, x = 0.02f, y = -0.02f, kind = PartKind.METAL,
                scale = v(0.095f, 0.09f, 0.10f)),
            part(helmMesh, HEAD, x = 0.01f, y = 0.03f, kind = PartKind.METAL,
                scale = v(0.155f, 0.165f, 0.150f)),
            part(crestMesh, HEAD, x = -0.01f, y = 0.22f, kind = PartKind.GOLD),
            part(Prims.box(0.16f, 0.03f, 0.19f), HEAD, x = 0.10f, y = 0.02f, kind = PartKind.METAL),
            // Руки.
            ball(SHOULDER_R, 0.135f, PartKind.METAL, scale = v(1f, 0.8f, 1.1f)),
            ball(SHOULDER_L, 0.135f, PartKind.METAL, scale = v(1f, 0.8f, 1.1f)),
            limb(tubeTaper, SHOULDER_R, skeleton.joint(SHOULDER_R, ELBOW_R), 0.062f),
            limb(tubeTaper, SHOULDER_L, skeleton.joint(SHOULDER_L, ELBOW_L), 0.062f),
            ball(ELBOW_R, 0.065f, PartKind.METAL),
            ball(ELBOW_L, 0.065f, PartKind.METAL),
            limb(tubeTaper, ELBOW_R, skeleton.joint(ELBOW_R, WRIST_R), 0.058f, PartKind.METAL, from = 0.10f),
            limb(tubeTaper, ELBOW_L, skeleton.joint(ELBOW_L, WRIST_L), 0.058f, PartKind.METAL, from = 0.10f),
            ball(WRIST_R, 0.058f, PartKind.METAL),
            ball(WRIST_L, 0.058f, PartKind.METAL),
            // Ноги.
            limb(tubeTaper, HIP_R, skeleton.joint(HIP_R, KNEE_R), 0.095f),
            limb(tubeTaper, HIP_L, skeleton.joint(HIP_L, KNEE_L), 0.095f),
            ball(KNEE_R, 0.085f, PartKind.METAL),
            ball(KNEE_L, 0.085f, PartKind.METAL),
            limb(tubeTaper, KNEE_R, skeleton.joint(KNEE_R, ANKLE_R), 0.082f, PartKind.METAL, till = 0.94f),
            limb(tubeTaper, KNEE_L, skeleton.joint(KNEE_L, ANKLE_L), 0.082f, PartKind.METAL, till = 0.94f),
            part(bootMesh, ANKLE_R, x = 0.05f, y = -0.005f, kind = PartKind.METAL),
            part(bootMesh, ANKLE_L, x = 0.05f, y = -0.005f, kind = PartKind.METAL),
            part(hipPlate, HIP_R, x = 0.11f, y = -0.16f, kind = PartKind.METAL),
            part(hipPlate, HIP_L, x = 0.11f, y = -0.16f, kind = PartKind.METAL),
            // Щит на левом предплечье: полотно, умбон и окантовка.
            part(shieldMesh, WRIST_L, x = 0.10f, y = 0.06f, kind = PartKind.METAL),
            part(bossMesh, WRIST_L, x = 0.14f, y = 0.06f, kind = PartKind.GOLD,
                scale = v(0.05f, 0.09f, 0.09f)),
            part(Prims.box(0.05f, 0.90f, 0.06f), WRIST_L, x = 0.10f, y = 0.06f, z = 0.25f,
                kind = PartKind.GOLD),
            part(Prims.box(0.05f, 0.90f, 0.06f), WRIST_L, x = 0.10f, y = 0.06f, z = -0.25f,
                kind = PartKind.GOLD),
            // Копьё в правой руке: наконечник впереди, пятка за кулаком.
            part(spearMesh, WRIST_R, kind = PartKind.METAL, rest = spearRest),
        ),
    )
}

/**
 * Вихрь: светящееся ядро и спираль щупалец.
 *
 * <p>Ядро стоит на месте, а движение делают щупальца: каждое качается по своей
 * фазе, и вместе они идут волной. Целиком фигура не вращается — иначе она
 * читается вертушкой, а не вихрем.
 */
internal object Wisp {
    const val ROOT = 0
    const val CORE = 1
    const val FIRST_TENDRIL = 2

    /** Сколько щупалец в спирали: шесть дают воронку без просветов. */
    const val TENDRILS = 6
    const val TENDRIL_BONES = 2

    private val baseAngle = listOf(0f, 1.05f, 2.10f, 3.14f, 4.19f, 5.24f)

    val skeleton: Skeleton = run {
        val bones = mutableListOf(
            Bone(-1, v(0f, 1.05f, 0f)),
            Bone(ROOT, v(0f, 0f, 0f)),
        )
        baseAngle.forEachIndexed { index, angle ->
            // Винтовая раскладка: каждое следующее щупальце ниже и дальше.
            val r = 0.17f + index * 0.010f
            val y = -0.02f - index * 0.02f
            val hip = bones.size
            bones += Bone(CORE, v(r * kotlin.math.cos(angle), y, r * kotlin.math.sin(angle)))
            // Колено уводит щупальце наружу и вниз, вторая кость загибает его
            // внутрь: без загиба выходит зонтик на ножках, а не воронка.
            bones += Bone(
                hip,
                v(0.22f * kotlin.math.cos(angle), -0.26f, 0.22f * kotlin.math.sin(angle)),
            )
        }
        Skeleton(bones)
    }

    private val coreMesh = Prims.ball(14, 10)
    private val tendrilMesh = Prims.tube(0.55f, 10)

    val mannequin: Mannequin = run {
        val parts = mutableListOf(
            // Ядро: внешняя дымка и горячая середина.
            part(coreMesh, CORE, kind = PartKind.CLOAK, scale = v(0.175f, 0.165f, 0.175f)),
            part(coreMesh, CORE, kind = PartKind.ACCENT, scale = v(0.095f, 0.090f, 0.095f)),
            part(coreMesh, CORE, kind = PartKind.ACCENT, scale = v(0.045f, 0.040f, 0.045f)),
        )
        for (index in 0 until TENDRILS) {
            val bone = FIRST_TENDRIL + index * TENDRIL_BONES
            val next = bone + 1
            parts += limb(tendrilMesh, bone, skeleton.joint(bone, next), 0.040f, PartKind.CLOAK)
            parts += limb(tendrilMesh, next, v(-0.12f, -0.36f, 0f), 0.022f, PartKind.CLOAK)
            // Искры на кончиках: дают масштаб и цвет стихии.
            parts += ball(next, 0.020f, PartKind.ACCENT, at = v(-0.12f, -0.36f, 0f))
        }
        Mannequin(kind = FigureKind.WISP, skeleton = skeleton, parts = parts, height = 1.30f)
    }
}

/** Все фигуры проекта: выбор по id врага, как в 2D. */
internal object Figures3d {
    /**
     * Фигуры берутся из `models/`, если рядом с игрой лежат модели:
     * тогда на арене те же тела, что на листе спрайтов. Примитивы ниже
     * остаются запасным путём — без файлов игра всё равно поднимается.
     */
    fun hero(): Mannequin = GltfRig.mannequin(FigureKind.HERO) ?: Hero.mannequin

    fun enemy(id: String): Mannequin = when (id) {
        "frost-warden" -> GltfRig.mannequin(FigureKind.WARDEN) ?: Warden.mannequin
        "gale-wisp" -> GltfRig.mannequin(FigureKind.WISP) ?: Wisp.mannequin
        else -> GltfRig.mannequin(FigureKind.CRAWLER) ?: Crawler.mannequin
    }

    /** Все виды: по ним идут проверки геометрии и лист фигур. */
    fun all(): List<Mannequin> = listOf(
        hero(),
        enemy(""),
        enemy("frost-warden"),
        enemy("gale-wisp"),
    )
}
