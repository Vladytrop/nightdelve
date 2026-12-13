package com.game.nightdelve.ui.render

import kotlin.math.sqrt

/**
 * Цвета 3D-сцены. Отдельно от `Palette`, потому что здесь нужны тройки float
 * для шейдера, а не `Color` для Compose.
 *
 * <p>Материал задаётся видом части, а не текстурой: растр в проекте запрещён,
 * объём держится на свете.
 */
internal object Palette3d {

    val background = rgb(0x0D1014)
    val surface = rgb(0x151A21)
    val floorBase = rgb(0x1B222B)
    val podium = rgb(0x2A3340)
    val steel = rgb(0xA9C3DA)
    val gold = rgb(0xE3A857)

    /**
     * Направление к свету: сверху, слева и чуть на зрителя — то же, что
     * `LIGHT` в 2D. Единичный вектор, иначе яркость поплывёт.
     */
    val lightDir = normalize(-1f, 1.15f, -0.85f)

    fun fromArgb(argb: Int): FloatArray = floatArrayOf(
        ((argb shr 16) and 0xFF) / 255f,
        ((argb shr 8) and 0xFF) / 255f,
        (argb and 0xFF) / 255f,
    )

    /** Смесь двух цветов: нужна для подъёма массы к свету. */
    fun mix(a: FloatArray, b: FloatArray, t: Float): FloatArray = floatArrayOf(
        a[0] + (b[0] - a[0]) * t,
        a[1] + (b[1] - a[1]) * t,
        a[2] + (b[2] - a[2]) * t,
    )

    /**
     * Цвет материала. `mass` — тёмная основа фигуры (та же, что в 2D):
     * кромка и объём делают её читаемой, а не заливка.
     */
    fun material(kind: PartKind, mass: FloatArray, accent: FloatArray): FloatArray = when (kind) {
        PartKind.BODY -> mass        // Плащ темнее корпуса: иначе фигура читается одной капсулой.
        PartKind.CLOAK -> mass.copyOf().also { it[0] *= 0.72f; it[1] *= 0.72f; it[2] *= 0.78f }
        // Сталь не темнится: на тёмной арене иначе меч и доспех сливаются с
        // массой. Объём ей даёт блик в шейдере, а не затемнение основы.
        PartKind.METAL -> steel.copyOf()
        // Тёмная сталь — вторая ступень: щит, наголенники, набедренники.
        // Без неё фигура из одних ролей `metal` и `metal_dark` читается
        // одним светлым пятном.
        PartKind.METAL_DARK -> steel.copyOf().also { it[0] *= 0.62f; it[1] *= 0.68f; it[2] *= 0.78f }
        // Железо — прорезь шлема и кромки: почти чёрное, чтобы деталь читалась
        // провалом, а не ещё одним оттенком стали.
        PartKind.IRON -> steel.copyOf().also { it[0] *= 0.20f; it[1] *= 0.22f; it[2] *= 0.27f }
        PartKind.GOLD -> gold
        PartKind.ACCENT -> accent
    }

    private fun rgb(value: Int): FloatArray = floatArrayOf(
        ((value shr 16) and 0xFF) / 255f,
        ((value shr 8) and 0xFF) / 255f,
        (value and 0xFF) / 255f,
    )

    private fun normalize(x: Float, y: Float, z: Float): FloatArray {
        val length = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / length, y / length, z / length)
    }
}
