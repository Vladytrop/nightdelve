package com.game.nightdelve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Силуэт-тест: те же контуры, что на арене, залитые одним цветом на светлом
 * фоне. Нужен, чтобы проверять форму без света, цвета и подписей — если фигуры
 * различаются здесь, они различаются и в бою.
 *
 * <p>Открывается отдельным окном (`NIGHTDELVE_SILHOUETTES`), потому что кадр
 * арены для этой проверки не годится: масса темнее фона, и по яркости контур
 * уже не выделить.
 */
@Composable
internal fun SilhouetteSheet() {
    val rows = listOf(48.dp to "48 px", 96.dp to "96 px", 168.dp to "168 px")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE7E4DF))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        for ((height, label) in rows) {
            Text(
                text = label,
                color = Color(0xFF6E6A64),
                fontSize = 11.sp,
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height + 16.dp),
            ) {
                val target = height.toPx()
                val groundY = target + 8.dp.toPx()
                val slot = size.width / 4f
                FIGURES.forEachIndexed { i, figure ->
                    drawSilhouette(
                        figure = figure,
                        left = i * slot,
                        slotWidth = slot,
                        targetHeight = target,
                        groundY = groundY,
                        color = Color(0xFF14181D),
                    )
                }
            }
        }
    }
}

private val FIGURES: List<Figure> by lazy {
    listOf(
        Figures.delver,
        Figures.enemy("crawler"),
        Figures.enemy("frost-warden"),
        Figures.enemy("gale-wisp"),
    )
}

/** Ставит контур по центру слота и прижимает низ к `groundY`. */
private fun DrawScope.drawSilhouette(
    figure: Figure,
    left: Float,
    slotWidth: Float,
    targetHeight: Float,
    groundY: Float,
    color: Color,
) {
    val bounds = figure.bounds
    if (bounds.height <= 0f) return
    val s = targetHeight / bounds.height
    val width = bounds.width * s
    val x = left + slotWidth / 2f - width / 2f - bounds.left * s
    val y = groundY - bounds.bottom * s

    translate(x, y) {
        scale(s, s, pivot = Offset.Zero) {
            drawPath(figure.outline, color)
            // Снаряжение — часть формы: клинок, гарда и щит лежат поверх массы,
            // и без них силуэт проверяет только тело.
            figure.gold.forEach { drawPath(it, color) }
            figure.accents.forEach { drawPath(it, color) }
        }
    }
}
