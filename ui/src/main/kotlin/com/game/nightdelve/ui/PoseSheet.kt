package com.game.nightdelve.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.element.Element
import com.game.nightdelve.ui.render.SceneState

/**
 * Экран-полоса фаз удара в 3D. Включается `NIGHTDELVE_POSES=1` и нужен для
 * проверки анимации по одному кадру: бой на 1× короче, чем снимает отладочный
 * мост, поэтому в бою фазу замаха не поймать.
 *
 * <p>Как силуэт-тест из 004: это инструмент, а не экран игры.
 */
@Composable
internal fun PoseSheet() {
    val arena = remember { GlArena() }
    var clock by remember { mutableStateOf(0L) }
    // Режим задаётся значением флага: `1` — фазы удара, `death` — фазы
    // падения, `figures` — лист всех фигур в стойке.
    val mode = remember { System.getenv("NIGHTDELVE_POSES") }
    val deaths = mode == "death"
    val focus = remember {
        mode?.takeIf { it.lowercase() in setOf("hero", "crawler", "warden", "wisp") } ?: ""
    }
    val figures = mode == "figures" || focus.isNotEmpty()

    LaunchedEffect(arena) {
        arena.start()
        while (true) {
            withFrameNanos { clock = it / 1_000_000L }
        }
    }

    // Состояние сцены собирается в композиции, а не в SideEffect: чтение часов
    // внутри эффекта не подписывает композицию на их изменение, и запрос кадра
    // уходил бы ровно один раз.
    val sceneState = SceneState(
        clock = clock,
        enemyId = "",
        heroRim = Palette.steel.toArgb(),
        enemyRim = elementColor(Element.FIRE).toArgb(),
        heroAccent = elementColor(Element.WIND).toArgb(),
        enemyAccent = elementColor(Element.FIRE).toArgb(),
        heroMass = heroMass().toArgb(),
        enemyMass = elementMass(Element.FIRE).toArgb(),
        poseStrip = !deaths && !figures,
        deathStrip = deaths,
        figureStrip = figures,
        figureFocus = focus,
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.background)
            .padding(12.dp)
            .onSizeChanged { arena.resize(it.width, it.height) },
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = arena.frame

        // Запрос кадра — вне условия на готовый кадр: иначе получается
        // блокировка (кадра нет → запроса нет → кадра не будет).
        SideEffect {
            arena.request(sceneState)
            arena.publish()
        }

        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = when {
                    deaths -> "Фазы падения"
                    focus.isNotEmpty() -> "Фигура $focus"
                    figures -> "Лист фигур"
                    else -> "Фазы удара"
                },
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                arena.error ?: "3D поднимается…",
                color = Palette.muted,
                fontSize = 13.sp,
            )
        }
    }
}
