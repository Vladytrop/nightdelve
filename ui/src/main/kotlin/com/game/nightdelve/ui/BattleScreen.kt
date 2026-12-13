package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.CombatEngine
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.element.Element
import kotlinx.coroutines.delay

@Composable
fun BattleScreen(
    content: ContentLibrary,
    config: RunConfig,
    result: CombatEngine.BattleResult,
    onDone: () -> Unit,
) {
    val events = result.events()
    var index by remember(result) { mutableStateOf(0) }
    var speed by remember(result) { mutableStateOf(1) }

    val hero = remember(result) { result.finalState().hero().orElseThrow() }
    val enemy = remember(result) { result.finalState().opponentOf(hero.id()).orElseThrow() }
    val names = mapOf(hero.id() to hero.name(), enemy.id() to enemy.name())
    val startHp = mapOf(hero.id() to hero.maxHp(), enemy.id() to enemy.maxHp())

    LaunchedEffect(result, speed) {
        while (index < events.size) {
            delay((360L / speed).coerceAtLeast(70L))
            index += 1
        }
    }

    val frame = remember(events, index) { replay(events, index, startHp, names, startHp) }

    LaunchedEffect(index) {
        if (index >= events.size) {
            delay(600)
            onDone()
        }
    }

    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Бой", color = Palette.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "seed ${config.seed}",
                    color = Palette.muted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Button(
                    onClick = { speed = if (speed >= 4) 1 else speed + 1 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.surfaceRaised,
                        contentColor = Palette.text,
                    ),
                ) { Text("Скорость ${speed}×") }
                TextButton(onClick = { index = events.size }) {
                    Text("Пропустить", color = Palette.gold)
                }
            }
        }

        UnitBar(
            name = enemy.name(),
            element = enemy.element(),
            hp = frame.hp[enemy.id()] ?: enemy.maxHp(),
            maxHp = enemy.maxHp(),
            color = Palette.danger,
        )

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Palette.surface)
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                frame.feed.forEach { line ->
                    Text(
                        line,
                        color = if (line.startsWith(" ")) Palette.muted else Palette.text,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        UnitBar(
            name = hero.name(),
            element = hero.element(),
            hp = frame.hp[hero.id()] ?: hero.maxHp(),
            maxHp = hero.maxHp(),
            color = Palette.wind,
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                config.loadout.techniques().forEach { technique ->
                    val used = frame.lastTechniqueId == technique.id()
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (used) Palette.surfaceRaised else Palette.background)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ElementDot(technique.element(), 6)
                            Text(
                                technique.name(),
                                color = if (used) Palette.gold else Palette.muted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }

            Text(
                frame.feed.lastOrNull() ?: "",
                color = Palette.muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun UnitBar(
    name: String,
    element: Element,
    hp: Int,
    maxHp: Int,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ElementDot(element)
                Text(name, color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "$hp / $maxHp",
                color = Palette.muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        HpBar(fraction = hp.toFloat() / maxHp, color = color, height = 8)
    }
}
