package com.game.nightdelve.ui.render

import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Фигуры для 3D-арены. Авторская поза у всех одна: фигура стоит в начале
 * координат, смотрит в `+X`, растёт по `Y`, вбок — `Z`. Врага арена
 * разворачивает на 180°, поэтому здесь зеркалить ничего не нужно.
 *
 * <p>Пропорции в метрах: рост героя 1.85, ползун низкий и широкий, страж
 * выше героя, вихрь висит над полом.
 */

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

// Геометрия общая для всех фигур: считается один раз, а не на каждый кадр.
private val limbThin = Prims.frustum(0.05f, 0.055f, 0.30f, 8)
private val limbThinLow = Prims.frustum(0.042f, 0.048f, 0.28f, 8)
private val limbLeg = Prims.frustum(0.075f, 0.085f, 0.46f, 10)
private val limbShin = Prims.frustum(0.05f, 0.062f, 0.44f, 10)
private val torsoMesh = Prims.frustum(0.21f, 0.24f, 0.52f, 12)
private val waistMesh = Prims.frustum(0.18f, 0.19f, 0.14f, 12)
private val cloakMesh = Prims.frustum(0.24f, 0.155f, 0.62f, 12)
private val hoodMesh = Prims.frustum(0.145f, 0.045f, 0.20f, 12)
private val hoodDome = Prims.sphere(0.155f, 12, 8)
private val headMesh = Prims.sphere(0.135f, 12, 8)
private val jointMesh = Prims.sphere(0.075f, 10, 6)
private val footMesh = Prims.box(0.26f, 0.09f, 0.12f)
private val bladeMesh = Prims.box(0.035f, 0.95f, 0.09f)
private val guardMesh = Prims.box(0.06f, 0.05f, 0.26f)
private val pommelMesh = Prims.sphere(0.035f, 8, 6)

/**
 * Герой: капюшон, плащ, клинок в правой руке. Скелет — одиннадцать костей,
 * чтобы рука с клинком могла замахиваться отдельно от корпуса.
 */
internal object Hero {
    val skeleton = Skeleton(
        listOf(
            Bone(-1, v(0f, 0.95f, 0f)),      // 0 корень, таз
            Bone(0, v(0f, 0.02f, 0f)),       // 1 корпус
            Bone(1, v(0f, 0.46f, 0f)),       // 2 голова
            Bone(1, v(0f, 0.38f, 0.25f)),    // 3 плечо правое
            Bone(3, v(0f, -0.30f, 0f)),      // 4 локоть правое
            Bone(1, v(0f, 0.38f, -0.25f)),   // 5 плечо левое
            Bone(5, v(0f, -0.30f, 0f)),      // 6 локоть левое
            Bone(0, v(0f, 0f, 0.12f)),       // 7 бедро правое
            Bone(7, v(0f, -0.46f, 0f)),      // 8 колено правое
            Bone(0, v(0f, 0f, -0.12f)),      // 9 бедро левое
            Bone(9, v(0f, -0.46f, 0f)),      // 10 колено левое
            Bone(4, v(0f, -0.28f, 0f)),      // 11 кисть с клинком
        ),
    )

    val mannequin = Mannequin(
        kind = FigureKind.HERO,
        skeleton = skeleton,
        height = 1.85f,
        parts = listOf(
            part(waistMesh, 0, y = 0.0f),
            part(torsoMesh, 1, y = 0.26f),
            part(cloakMesh, 1, y = 0.14f, kind = PartKind.CLOAK),
            part(headMesh, 2, y = -0.01f),
            // Капюшон: купол плюс короткий конус сверху. Один конус читался
            // шипом на голове, а не тканью.
            part(hoodDome, 2, y = 0.01f),
            part(hoodMesh, 2, y = 0.13f),
            part(jointMesh, 3),
            part(limbThin, 3, y = -0.15f),
            part(limbThinLow, 4, y = -0.14f),
            part(jointMesh, 5),
            part(limbThin, 5, y = -0.15f),
            part(limbThinLow, 6, y = -0.14f),
            part(limbLeg, 7, y = -0.23f),
            part(limbShin, 8, y = -0.22f),
            part(footMesh, 8, x = 0.06f, y = -0.44f),
            part(limbLeg, 9, y = -0.23f),
            part(limbShin, 10, y = -0.22f),
            part(footMesh, 10, x = 0.06f, y = -0.44f),
            part(guardMesh, 11, y = -0.02f, kind = PartKind.GOLD),
            part(pommelMesh, 11, y = -0.10f, kind = PartKind.GOLD),
            part(bladeMesh, 11, y = 0.44f, kind = PartKind.METAL),
        ),
    )
}

/**
 * Ползун: низкий панцирь на шести лапах, голова впереди. Костей много, но
 * они дешёвые: каждая лапа — бедро и голень, дальше только повороты.
 */
internal object Crawler {
    private val shellMesh = Prims.sphere(0.5f, 14, 8)
    private val headMeshLow = Prims.sphere(0.16f, 10, 7)
    private val mandibleMesh = Prims.frustum(0.02f, 0.008f, 0.18f, 6)
    private val legUpper = Prims.frustum(0.035f, 0.04f, 0.22f, 6)
    private val legLower = Prims.frustum(0.022f, 0.03f, 0.24f, 6)

    val skeleton: Skeleton = run {
        val bones = mutableListOf(Bone(-1, v(0f, 0.42f, 0f)), Bone(0, v(0.52f, -0.06f, 0f)))
        // Три пары лап: привязка вдоль корпуса и зеркально по бокам.
        for (i in 0 until 3) {
            for (side in listOf(1f, -1f)) {
                val x = 0.26f - i * 0.28f
                val hip = bones.size
                bones += Bone(0, v(x, -0.08f, side * 0.30f))
                bones += Bone(hip, v(0f, -0.10f, side * 0.16f))
            }
        }
        Skeleton(bones)
    }

    val mannequin: Mannequin = run {
        val parts = mutableListOf(
            // Панцирь приплюснут: без масштаба по Y он читается шаром.
            part(shellMesh, 0, x = 0.06f, y = 0.08f, scale = Vector3f(1.0f, 0.42f, 0.78f)),
            part(headMeshLow, 1),
            part(mandibleMesh, 1, x = -0.14f, y = -0.06f, kind = PartKind.METAL),
            part(mandibleMesh, 1, x = -0.10f, y = -0.10f, kind = PartKind.METAL),
        )
        for (i in 2 until skeleton.bones.size step 2) {
            parts += part(legUpper, i, y = -0.11f)
            parts += part(legLower, i + 1, y = -0.12f)
        }
        Mannequin(kind = FigureKind.CRAWLER, skeleton = skeleton, parts = parts, height = 0.75f)
    }
}

/** Страж: пластинчатая броня, щит-башня слева, копьё справа. */
internal object Warden {
    private val bodyMesh = Prims.box(0.52f, 0.66f, 0.42f)
    private val pauldronMesh = Prims.sphere(0.16f, 10, 6)
    private val helmMesh = Prims.frustum(0.17f, 0.11f, 0.24f, 10)
    private val legMesh = Prims.frustum(0.09f, 0.10f, 0.50f, 10)
    private val bootMesh = Prims.box(0.30f, 0.10f, 0.16f)
    private val shieldMesh = Prims.box(0.07f, 0.76f, 0.46f)
    private val spearMesh = Prims.frustum(0.022f, 0.018f, 1.95f, 6)
    private val tipMesh = Prims.frustum(0.005f, 0.055f, 0.24f, 6)

    val skeleton = Skeleton(
        listOf(
            Bone(-1, v(0f, 1.00f, 0f)),      // 0 корень
            Bone(0, v(0f, 0.10f, 0f)),       // 1 корпус
            Bone(1, v(0f, 0.46f, 0f)),       // 2 шея и голова
            Bone(1, v(0f, 0.34f, 0.32f)),    // 3 плечо со щитом
            Bone(1, v(0f, 0.34f, -0.32f)),   // 4 плечо с копьём
            Bone(0, v(0f, 0f, 0.16f)),       // 5 бедро
            Bone(0, v(0f, 0f, -0.16f)),      // 6 бедро
        ),
    )

    val mannequin = Mannequin(
        kind = FigureKind.WARDEN,
        skeleton = skeleton,
        height = 2.0f,
        parts = listOf(
            part(bodyMesh, 1, y = 0.30f),
            part(pauldronMesh, 3),
            part(pauldronMesh, 4),
            part(helmMesh, 2, y = 0.06f),
            part(legMesh, 5, y = -0.25f),
            part(bootMesh, 5, x = 0.04f, y = -0.50f),
            part(legMesh, 6, y = -0.25f),
            part(bootMesh, 6, x = 0.04f, y = -0.50f),
            // Щит плоскостью к противнику: поворот вокруг Y ставит коробку ребром.
            part(shieldMesh, 3, x = 0.16f, y = -0.10f, kind = PartKind.METAL),
            part(spearMesh, 4, x = 0.10f, y = -0.30f, kind = PartKind.METAL),
            part(tipMesh, 4, x = 0.10f, y = 0.80f, kind = PartKind.METAL),
        ),
    )
}

/**
 * Вихрь: серп завихрения с ядром. Плоский серп честной геометрией дорог,
 * поэтому тело — приплюснутая сфера с отростками, а ядро светится отдельно.
 */
internal object Wisp {
    private val bodyMesh = Prims.sphere(0.42f, 14, 8)
    private val coreMesh = Prims.sphere(0.11f, 10, 6)
    private val tendrilMesh = Prims.frustum(0.015f, 0.075f, 0.52f, 7)

    private val tiltZ = Quaternionf().rotateZ(1.35f)

    val skeleton = Skeleton(
        listOf(
            Bone(-1, v(0f, 1.05f, 0f)),   // 0 корень, висит над полом
            Bone(0, v(0f, 0f, 0f)),       // 1 серп
            Bone(1, v(-0.30f, -0.18f, 0f)),
            Bone(1, v(0.34f, -0.10f, 0f)),
        ),
    )

    val mannequin = Mannequin(
        kind = FigureKind.WISP,
        skeleton = skeleton,
        height = 1.5f,
        parts = listOf(
            part(bodyMesh, 1, scale = Vector3f(0.9f, 0.9f, 0.42f)),
            part(coreMesh, 1, x = 0.10f, y = 0.02f, kind = PartKind.ACCENT),
            part(tendrilMesh, 2, y = -0.16f, kind = PartKind.CLOAK),
            part(tendrilMesh, 3, y = -0.14f, kind = PartKind.CLOAK, rest = tiltZ),
        ),
    )
}

/** Все фигуры проекта: выбор по id врага, как в 2D. */
internal object Figures3d {
    fun hero(): Mannequin = Hero.mannequin

    fun enemy(id: String): Mannequin = when (id) {
        "frost-warden" -> Warden.mannequin
        "gale-wisp" -> Wisp.mannequin
        else -> Crawler.mannequin
    }
}
