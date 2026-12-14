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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.game.nightdelve.core.combat.Loadout
import com.game.nightdelve.core.content.Charm
import com.game.nightdelve.core.content.ContentLoader
import com.game.nightdelve.core.content.HeroPath
import com.game.nightdelve.core.content.Technique
import com.game.nightdelve.core.run.DelveRun
import com.game.nightdelve.core.run.RunPhase
import com.game.nightdelve.ui.render.SpriteSet

fun main() = application {
    val content = remember { ContentLoader().load() }
    // Спуск создаётся один раз: план и контент в нём неизменны, меняется только состояние.
    val delve = remember(content) { DelveRun(content.plan(), content) }
    val windowState = rememberWindowState(width = 1120.dp, height = 840.dp)

    Window(
        onCloseRequest = ::exitApplication,
        title = "Nightdelve — спуск",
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
        // Спрайты по умолчанию; без атласов остаются плоские фигуры.
        // Причина выбора идёт в лог.
        val sprites = remember {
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
        var screen by remember { mutableStateOf<Screen>(Screen.Setup) }
        var path by remember { mutableStateOf(content.defaultPath()) }
        var techniques by remember { mutableStateOf(content.startingTechniques(path)) }
        var charms by remember { mutableStateOf(content.charms().take(Loadout.CHARM_SLOTS)) }
        var seedText by remember { mutableStateOf("1") }

        fun startRun(seed: Long) {
            screen = Screen.Delve(delve.start(seed, path, Loadout(techniques, charms)))
        }

        // Бой кончился: победа ведёт к награде, смерть или финал — к итогу.
        fun afterFight(fight: DelveRun.Fight) {
            val next = fight.state()
            screen = if (next.phase() == RunPhase.REWARD) {
                Screen.Reward(next, delve.offer(next))
            } else {
                Screen.Summary(next, fight)
            }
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
                } else when (val current = screen) {
                    Screen.Setup -> SetupScreen(
                        content = content,
                        paths = content.paths(),
                        selectedPath = path,
                        selectedTechniques = techniques,
                        selectedCharms = charms,
                        seedText = seedText,
                        onSelectPath = { chosen: HeroPath ->
                            if (chosen.id() != path.id()) {
                                path = chosen
                                techniques = content.startingTechniques(chosen)
                            }
                        },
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
                        onSeed = { seedText = it.filter { ch -> ch.isDigit() || ch == '-' } },
                        onStart = { startRun(seedText.toLongOrNull() ?: 0L) },
                    )

                    is Screen.Delve -> {
                        val state = current.state
                        DelveScreen(
                            content = content,
                            delve = delve,
                            state = state,
                            onFight = {
                                val fight = delve.fight(state)
                                screen = Screen.Battle(state, fight)
                            },
                            onLeave = { screen = Screen.Setup },
                        )
                    }

                    is Screen.Battle -> BattleScreen(
                        content = content,
                        before = current.before,
                        fight = current.fight,
                        onDone = { afterFight(current.fight) },
                        sprites = sprites,
                    )

                    is Screen.Reward -> RewardScreen(
                        content = content,
                        state = current.state,
                        offer = current.offer,
                        onClaim = { card: Int, slot: Int ->
                            screen = Screen.Delve(
                                delve.claim(current.state, current.offer, card, slot),
                            )
                        },
                    )

                    is Screen.Summary -> RunSummaryScreen(
                        summary = delve.summary(current.state),
                        lastFight = current.lastFight,
                        // Новый спуск — другой seed: иначе игрок повторяет тот же забег.
                        onRestart = {
                            val next = (current.state.seed()) + 1L
                            seedText = next.toString()
                            startRun(next)
                        },
                        onSetup = { screen = Screen.Setup },
                    )
                }
            }
        }
    }
}
