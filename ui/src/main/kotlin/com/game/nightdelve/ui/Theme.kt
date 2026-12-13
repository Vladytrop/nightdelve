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
}

fun elementColor(element: Element): Color = when (element) {
    Element.FIRE -> Palette.fire
    Element.WATER -> Palette.water
    Element.WIND -> Palette.wind
}

fun statusLabel(kind: String): String = when (kind) {
    "BURN" -> "горение"
    "SLOW" -> "замедление"
    "SHIELD" -> "щит"
    else -> kind.lowercase()
}
