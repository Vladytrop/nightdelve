package com.game.nightdelve.ui

import androidx.compose.ui.graphics.Color
import com.game.nightdelve.core.element.Element

/** Палитра: тёмный сланец, тёплый акцент, цвет на стихию. */
object Palette {
    val background = Color(0xFF0D1014)
    val surface = Color(0xFF151A21)
    val surfaceRaised = Color(0xFF1C232C)
    val border = Color(0xFF2A3340)
    val text = Color(0xFFE7ECF3)
    val muted = Color(0xFF8A96A6)
    val gold = Color(0xFFE3A857)
    val fire = Color(0xFFE06A45)
    val water = Color(0xFF4E9DD8)
    val wind = Color(0xFF5CBE8E)
    val danger = Color(0xFFD9564F)

    /** Подиум за фигурами: чуть светлее комнаты, чтобы кромка читалась. */
    val podium = Color(0xFF1B222B)

    /** Сталь героя: холодная кромка, чтобы не сливаться с огненным врагом. */
    val steel = Color(0xFFA9C3DA)

    /**
     * Основа массы фигуры — темнее комнаты. От фона это отличается в 2–3 раза
     * по яркости: только так тело читается силуэтом, а не наклейкой.
     */
    val void = Color(0xFF040608)
}

fun elementColor(element: Element): Color = when (element) {
    Element.FIRE -> Palette.fire
    Element.WATER -> Palette.water
    Element.WIND -> Palette.wind
}

/**
 * Масса врага: почти чёрная основа с лёгким оттенком стихии.
 *
 * <p>Считать массу от `background` нельзя: фон — светлый сланец, и 10 % цвета
 * поверх него давали яркость выше комнаты. Тело сливалось с фоном, оставался
 * один контур — «проволочный» рисунок вместо силуэта. Основой взята `void`,
 * а стихия добавляется только в оттенок, не в яркость.
 */
fun elementMass(element: Element): Color =
    androidx.compose.ui.graphics.lerp(Palette.void, elementColor(element), 0.09f)

/** Масса героя: та же темнота, но с холодным стальным оттенком. */
fun heroMass(): Color =
    androidx.compose.ui.graphics.lerp(Palette.void, Palette.steel, 0.05f)

fun statusLabel(kind: String): String = when (kind) {
    "BURN" -> "горение"
    "SLOW" -> "замедление"
    "SHIELD" -> "щит"
    else -> kind.lowercase()
}
