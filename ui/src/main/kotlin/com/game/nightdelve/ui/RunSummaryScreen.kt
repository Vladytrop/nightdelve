package com.game.nightdelve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.BattleAnalysis
import com.game.nightdelve.core.run.DelveRun
import com.game.nightdelve.core.run.RunPhase

/**
 * Итог спуска: докуда дошёл, чем закончилось и с чем игрок вышел.
 * Числа берутся из состояния забега и последнего боя, а не считаются заново.
 */
@Composable
fun RunSummaryScreen(
    summary: DelveRun.RunSummary,
    lastFight: DelveRun.Fight?,
    onRestart: () -> Unit,
    onSetup: () -> Unit,
) {
    val won = summary.phase() == RunPhase.VICTORIOUS
    val titleColor = if (won) Palette.wind else Palette.danger
    val analysis = lastFight?.let {
        BattleAnalysis.of(it.result().events(), summary.path().id())
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                summary.phase().displayName(),
                color = titleColor,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "${summary.path().name()} · ${summary.path().role()}",
                color = Palette.text,
                fontSize = 14.sp,
            )
            Text(
                "пройдено ${summary.floorsCleared()} из ${summary.totalFloors()} этажей · " +
                    "seed ${summary.seed()}",
                color = Palette.muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("этажей", "${summary.floorsCleared()} / ${summary.totalFloors()}")
            StatChip("HP", "${summary.hp()} / ${summary.maxHp()}")
            StatChip("наград", summary.taken().size.toString())
            if (analysis != null) {
                StatChip("нанесено", analysis.damageDealt().toString())
                StatChip("получено", analysis.damageTaken().toString())
                StatChip("критов", analysis.critHits().toString())
                StatChip("блоков", analysis.blockedHits().toString())
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Сборка на конец спуска", color = Palette.text, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold)
                    summary.loadout().techniques().forEachIndexed { index, technique ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "${index + 1}",
                                color = Palette.muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            ElementDot(technique.element(), 6)
                            Text(technique.name(), color = Palette.text, fontSize = 12.sp)
                        }
                    }
                    if (summary.loadout().charms().isNotEmpty()) {
                        Text(
                            summary.loadout().charms().joinToString(", ") { it.name() },
                            color = Palette.gold,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            Panel(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Что взято по пути", color = Palette.text, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold)
                    if (summary.taken().isEmpty()) {
                        Text("Наград не было: спуск кончился слишком рано.",
                            color = Palette.muted, fontSize = 12.sp)
                    } else {
                        summary.taken().forEach { card ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(card.title(), color = Palette.text, fontSize = 12.sp)
                                Text(
                                    when (card.kind()) {
                                        com.game.nightdelve.core.run.RewardCard.RewardKind.TECHNIQUE -> "техника"
                                        com.game.nightdelve.core.run.RewardCard.RewardKind.CHARM -> "пассивка"
                                        com.game.nightdelve.core.run.RewardCard.RewardKind.HEAL -> "лечение"
                                    },
                                    color = Palette.muted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            }
        }

        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Последний бой", color = Palette.text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(explain(won, summary, analysis), color = Palette.muted, fontSize = 13.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRestart,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Palette.gold,
                    contentColor = Palette.background,
                ),
            ) { Text("Новый спуск", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = onSetup) { Text("Сменить сборку") }
        }
    }
}

/** Объяснение итога по числам, а не по ощущениям. */
private fun explain(
    won: Boolean,
    summary: DelveRun.RunSummary,
    analysis: BattleAnalysis?,
): String {
    if (won) {
        return "Спуск пройден: ${summary.totalFloors()} этажей, HP ${summary.hp()} из " +
            "${summary.maxHp()}. Собранная сборка выдержала все три яруса."
    }
    if (analysis == null) {
        return "Спуск оборвался на этаже ${summary.floorsCleared() + 1}."
    }
    if (analysis.disadvantageHits() > analysis.advantageHits()) {
        return "На этаже ${summary.floorsCleared() + 1} стихия работала против тебя: " +
            "${analysis.disadvantageHits()} невыгодных ударов против " +
            "${analysis.advantageHits()} выгодных."
    }
    if (analysis.fallbackAttacks() >= 6) {
        return "Слишком много базовых ударов (${analysis.fallbackAttacks()}): техники не " +
            "успевали откатываться. Возьми что-то с коротким кулдауном."
    }
    return "Запас HP кончился на этаже ${summary.floorsCleared() + 1}: в этом бою получено " +
        "${analysis.damageTaken()} урона, нанесено ${analysis.damageDealt()}. " +
        "Пассивка на HP или лечение вернут запас."
}
