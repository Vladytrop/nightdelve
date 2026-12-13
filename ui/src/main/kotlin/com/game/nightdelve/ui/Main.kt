package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.game.nightdelve.core.combat.Loadout
import com.game.nightdelve.core.content.ContentLoader
import com.game.nightdelve.core.content.Technique
import com.game.nightdelve.core.content.Charm
import com.game.nightdelve.ui.render.SpriteSet

fun main() = application {
    val content = remember { ContentLoader().load() }
    val windowState = rememberWindowState(width = 1120.dp, height = 840.dp)

    Window(
        onCloseRequest = ::exitApplication,
        title = "Nightdelve — сборка и автобой",
        state = windowState,
    ) {
        val bridge = remember { DebugBridge(window) }
        LaunchedEffect(bridge) {
            runCatching { bridge.startIfRequested() }
                .onSuccess { url -> url?.let { println("Отладочный мост: $it") } }
                .onFailure { println("Отладочный мост не поднялся: ${it.message}") }
        }
        DisposableEffect(bridge) {
            onDispose { bridge.stop() }
        }

        val silhouettes = remember { System.getenv("NIGHTDELVE_SILHOUETTES") != null }
        val poseSheet = remember { System.getenv("NIGHTDELVE_POSES") != null }
        // Замер частоты кадровых часов: печатает, сколько раз Compose успел
        // пройти цикл отрисовки. Это НЕ время кадра и не частота монитора:
        // часы не ждут вертикальную синхронизацию, а счётчик сам их
        // запрашивает. Нужен как грубый признак «арена не упирается»;
        // честный замер fps требует внешнего инструмента.
        val fpsMeter = remember { System.getenv("NIGHTDELVE_FPS") != null }
        if (fpsMeter) {
            LaunchedEffect(Unit) {
                var frames = 0
                var since = withFrameMillis { it }
                while (true) {
                    val now = withFrameMillis { it }
                    frames++
                    val elapsed = now - since
                    if (elapsed >= 1000L) {
                        println("Тиков кадровых часов: ${frames * 1000L / elapsed}/с")
                        frames = 0
                        since = now
                    }
                }
            }
        }
        // Порядок путей: спрайты по умолчанию, 3D — только флагом для сравнения,
        // без атласов — прежние плоские фигуры. Причина выбора идёт в лог.
        val render3d = remember { System.getenv("NIGHTDELVE_RENDER") == "3d" }
        val sprites = remember {
            if (render3d) {
                null
            } else {
                SpriteSet.load().also { set ->
                    println(
                        if (set == null) {
                            "Арена: спрайтов нет, остаются плоские фигуры"
                        } else {
                            "Арена: спрайты, фигур ${set.size}"
                        },
                    )
                }
            }
        }
        // 3D-арена живёт всё время работы приложения: контекст GL дорог,
        // и пересоздавать его на каждый бой незачем. Поднимается только по флагу.
        val glArena = remember { if (render3d) GlArena() else null }
        DisposableEffect(glArena) {
            onDispose { glArena?.dispose() }
        }
        var screen by remember { mutableStateOf<Screen>(Screen.Setup) }
        var techniques by remember { mutableStateOf(content.techniques().take(Loadout.TECHNIQUE_SLOTS)) }
        var charms by remember { mutableStateOf(content.charms().take(Loadout.CHARM_SLOTS)) }
        var enemyId by remember { mutableStateOf(content.enemies().first().id()) }
        var seedText by remember { mutableStateOf("1") }

        fun start(config: RunConfig) {
            screen = Screen.Battle(config, runBattle(content, config))
        }

        MaterialTheme(
            colorScheme = darkColorScheme(
                background = Palette.background,
                surface = Palette.surface,
                primary = Palette.gold,
                onPrimary = Palette.background,
                onBackground = Palette.text,
                onSurface = Palette.text,
            ),
        ) {
            Box(Modifier.fillMaxSize().background(Palette.background)) {
                if (silhouettes) {
                    SilhouetteSheet()
                } else if (poseSheet) {
                    PoseSheet()
                } else when (val current = screen) {
                    Screen.Setup -> SetupScreen(
                        content = content,
                        selectedTechniques = techniques,
                        selectedCharms = charms,
                        enemyId = enemyId,
                        seedText = seedText,
                        onToggleTechnique = { technique: Technique ->
                            techniques = if (techniques.any { it.id() == technique.id() }) {
                                techniques.filterNot { it.id() == technique.id() }
                            } else if (techniques.size < Loadout.TECHNIQUE_SLOTS) {
                                techniques + technique
                            } else {
                                techniques
                            }
                        },
                        onToggleCharm = { charm: Charm ->
                            charms = if (charms.any { it.id() == charm.id() }) {
                                charms.filterNot { it.id() == charm.id() }
                            } else if (charms.size < Loadout.CHARM_SLOTS) {
                                charms + charm
                            } else {
                                charms
                            }
                        },
                        onEnemy = { enemyId = it },
                        onSeed = { seedText = it.filter { ch -> ch.isDigit() || ch == '-' } },
                        onStart = {
                            val config = RunConfig(
                                loadout = Loadout(techniques, charms),
                                enemyId = enemyId,
                                seed = seedText.toLongOrNull() ?: 0L,
                            )
                            start(config)
                        },
                    )

                    is Screen.Battle -> BattleScreen(
                        content = content,
                        config = current.config,
                        result = current.result,
                        onDone = { screen = Screen.Result(current.config, current.result) },
                        sprites = sprites,
                        gl = glArena,
                    )

                    is Screen.Result -> ResultScreen(
                        content = content,
                        config = current.config,
                        result = current.result,
                        onRetry = { start(current.config) },
                        onBack = { screen = Screen.Setup },
                    )
                }
            }
        }
    }
}
