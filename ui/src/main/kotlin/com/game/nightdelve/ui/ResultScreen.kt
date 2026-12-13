package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.BattleAnalysis
import com.game.nightdelve.core.combat.CombatEngine
import com.game.nightdelve.core.combat.Outcome
import com.game.nightdelve.core.content.ContentLibrary

@Composable
fun ResultScreen(
    content: ContentLibrary,
    config: RunConfig,
    result: CombatEngine.BattleResult,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val heroId = content.hero().id()
    val analysis = BattleAnalysis.of(result.events(), heroId)
    val outcome = result.outcome()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                outcome.displayName(),
                color = outcomeColor(outcome),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "seed ${config.seed} · действий ${analysis.actions()} · " +
                    "стихия: выгодно ${analysis.advantageHits()}, невыгодно ${analysis.disadvantageHits()}",
                color = Palette.muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("нанесено", analysis.damageDealt().toString())
            StatChip("получено", analysis.damageTaken().toString())
            StatChip("базовых ударов", analysis.fallbackAttacks().toString())
            StatChip("лечение в ноль", analysis.wastedHeals().toString())
            StatChip("seed", config.seed.toString())
        }

        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Урон по техникам", color = Palette.text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold)
                if (analysis.damageByTechnique().isEmpty()) {
                    Text("Урона не было.", color = Palette.muted, fontSize = 12.sp)
                } else {
                    analysis.damageByTechnique().entries
                        .sortedByDescending { it.value }
                        .forEach { entry ->
                            val name = analysis.techniqueNames()[entry.key] ?: entry.key
                            val share = analysis.sharePercent(entry.key)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(name, color = Palette.text, fontSize = 12.sp)
                                    Text(
                                        "${entry.value} · $share%",
                                        color = Palette.muted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Palette.background),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(share / 100f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Palette.gold),
                                    )
                                }
                            }
                        }
                }
            }
        }

        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Что случилось", color = Palette.text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(explain(outcome, analysis), color = Palette.muted, fontSize = 13.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onRetry) { Text("Повторить этот бой") }
            Button(
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Palette.gold,
                    contentColor = Palette.background,
                ),
            ) { Text("Изменить сборку", fontWeight = FontWeight.Bold) }
        }
    }
}

/** Объяснение исхода по числам, а не по ощущениям. */
private fun explain(outcome: Outcome, analysis: BattleAnalysis): String {
    if (outcome.isVictory()) {
        return "Сборка дожила до конца: ${analysis.damageDealt()} урона, " +
            "${analysis.fallbackAttacks()} базовых ударов. " +
            "Сравни с другими амулетами — победа ещё не значит, что сборка оптимальна."
    }
    if (outcome == Outcome.DEFEAT_TIMEOUT) {
        return "Истёк лимит действий: урона не хватило. Добавь тяжёлые техники вместо " +
            "защитных или подними стихийное преимущество."
    }
    if (analysis.disadvantageHits() > analysis.advantageHits()) {
        return "Стихия работала против тебя: ${analysis.disadvantageHits()} ударов по ×0.65 " +
            "против ${analysis.advantageHits()} по ×1.30. Смени школу техник под стихию врага."
    }
    if (analysis.fallbackAttacks() >= 4) {
        return "Слишком много базовых ударов (${analysis.fallbackAttacks()}): техники не " +
            "успевали откатываться. Возьми что-то с коротким кулдауном."
    }
    return "Урон не успел обогнать урон врага. Попробуй амулет на HP или лечение."
}
