package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.run.DelveRun
import com.game.nightdelve.core.run.RunState

/**
 * Экран спуска: где игрок находится, с чем идёт дальше и кто его ждёт.
 * Всё, что здесь показано, уже посчитано в `core`; экран только раскладывает.
 */
@Composable
fun DelveScreen(
    content: ContentLibrary,
    delve: DelveRun,
    state: RunState,
    onFight: () -> Unit,
    onLeave: () -> Unit,
) {
    val plan = delve.plan()
    val maxHp = delve.maxHp(state)
    val path = state.path()
    val enemy = delve.opponentOf(state)
    val tier = plan.tierOf(state.floor())
    val tierNumber = plan.tierNumber(state.floor())
    val floorInTier = plan.floorInTier(state.floor())
    val guardian = plan.isGuardianFloor(state.floor())
    val remaining = plan.totalFloors() - state.floor() + 1

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("NIGHTDELVE", color = Palette.gold, fontSize = 26.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                Text(
                    "Ярус $tierNumber · ${tier.name()} · этаж $floorInTier из ${tier.floorCount()}",
                    color = Palette.muted,
                    fontSize = 13.sp,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "seed ${state.seed()}",
                    color = Palette.muted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
                TextButton(onClick = onLeave) {
                    Text("Оставить спуск", color = Palette.muted)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(path.name(), color = Palette.text, fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold)
                            Text(path.role(), color = Palette.muted, fontSize = 11.sp)
                        }
                        ElementChip(path.element())
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("HP", color = Palette.muted, fontSize = 11.sp)
                            Text(
                                "${state.hp()} / $maxHp",
                                color = Palette.text,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        HpBar(
                            fraction = state.hp().toFloat() / maxHp.coerceAtLeast(1),
                            color = if (state.hp() * 100 < maxHp * 35) Palette.danger else Palette.wind,
                            height = 10,
                        )
                        Text(
                            "Осталось этажей: $remaining · наград взято: ${state.taken().size}",
                            color = Palette.muted,
                            fontSize = 11.sp,
                        )
                    }
                    Text("Сборка", color = Palette.text, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.loadout().techniques().forEachIndexed { index, technique ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "${index + 1}",
                                    color = Palette.muted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(14.dp),
                                )
                                ElementDot(technique.element(), 6)
                                Text(technique.name(), color = Palette.text, fontSize = 12.sp)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "КД ${technique.cooldownTurns()}",
                                    color = Palette.muted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                    if (state.loadout().charms().isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.loadout().charms().forEach { charm ->
                                Text(
                                    charm.name(),
                                    color = Palette.gold,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Palette.background)
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            Panel(Modifier.weight(1f), selected = guardian) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (guardian) "Страж яруса" else "Противник",
                            color = if (guardian) Palette.gold else Palette.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ElementChip(enemy.element())
                    }
                    Text(enemy.name(), color = Palette.text, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatChip("HP", enemy.maxHp().toString())
                        StatChip("атака", enemy.attack().toString())
                        StatChip("защита", enemy.defense().toString())
                        StatChip("скорость", enemy.speed().toString())
                    }
                    Text(enemy.description(), color = Palette.muted, fontSize = 12.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Техники", color = Palette.muted, fontSize = 11.sp)
                        content.techniquesOf(enemy).forEach { technique ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ElementDot(technique.element(), 5)
                                Text(technique.name(), color = Palette.text, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onFight,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (guardian) Palette.danger else Palette.gold,
                    contentColor = Palette.background,
                ),
                modifier = Modifier.height(46.dp),
            ) {
                Text(
                    if (guardian) "Бой со стражем" else "Спуститься на этаж ${state.floor()}",
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "Бой идёт сам: техники применяются по кругу слотов, порядок ротации — часть сборки.",
                color = Palette.muted,
                fontSize = 11.sp,
            )
        }
    }
}
