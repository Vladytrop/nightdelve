package com.game.nightdelve.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.Loadout
import com.game.nightdelve.core.content.Charm
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.content.Technique

@Composable
fun SetupScreen(
    content: ContentLibrary,
    selectedTechniques: List<Technique>,
    selectedCharms: List<Charm>,
    seedText: String,
    onToggleTechnique: (Technique) -> Unit,
    onToggleCharm: (Charm) -> Unit,
    onSeed: (String) -> Unit,
    onStart: () -> Unit,
) {
    val ready = selectedTechniques.size == Loadout.TECHNIQUE_SLOTS
    val stats = heroStats(content, selectedTechniques, selectedCharms)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("NIGHTDELVE", color = Palette.gold, fontSize = 26.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                Text("Сборка перед спуском", color = Palette.muted, fontSize = 13.sp)            }
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = seedText,
                    onValueChange = onSeed,
                    label = { Text("seed") },
                    singleLine = true,
                    modifier = Modifier.width(150.dp),
                )
                Button(
                    onClick = onStart,
                    enabled = ready,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.gold,
                        contentColor = Palette.background,
                    ),
                ) {
                    Text(if (ready) "Начать спуск" else "Заполни слоты", fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(content.hero().name(), color = Palette.text, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold)
                        ElementChip(content.hero().element())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatChip("HP", stats.maxHp.toString())
                        StatChip("атака", stats.attack.toString())
                        StatChip("защита", stats.defense.toString())
                        StatChip("скорость", stats.speed.toString())
                    }
                    Text(
                        content.hero().description(),
                        color = Palette.muted,
                        fontSize = 12.sp,
                    )
                }
            }

            Panel(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Спуск", color = Palette.text, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text(
                        "${content.plan().totalFloors()} этажей в ${content.plan().tiers().size} ярусах. " +
                            "Последний этаж яруса — страж.",
                        color = Palette.muted,
                        fontSize = 12.sp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        content.plan().tiers().forEachIndexed { index, tier ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "Ярус ${index + 1} · ${tier.name()}",
                                    color = Palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "${tier.floorCount()} этажей · страж: " +
                                        content.enemy(tier.guardianId())
                                            .map { it.name() }
                                            .orElse("неизвестен"),
                                    color = Palette.muted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                    Text(
                        "HP переносится между этажами: раны не лечатся сами. " +
                            "После каждого этажа — одна карта из трёх.",
                        color = Palette.muted,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        Column {
            SectionTitle(
                "Техники",
                "${selectedTechniques.size} / ${Loadout.TECHNIQUE_SLOTS}",
            )
            content.techniques().chunked(4).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { technique ->
                        TechniqueCard(
                            technique = technique,
                            chosen = selectedTechniques.any { it.id() == technique.id() },
                            modifier = Modifier.weight(1f),
                            onClick = { onToggleTechnique(technique) },
                        )
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        Column {
            SectionTitle("Амулеты", "${selectedCharms.size} / ${Loadout.CHARM_SLOTS}")
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content.charms().forEach { charm ->
                    CharmCard(
                        charm = charm,
                        chosen = selectedCharms.any { it.id() == charm.id() },
                        modifier = Modifier.weight(1f),
                        onClick = { onToggleCharm(charm) },
                    )
                }
            }
        }

        Text(
            "Бой идёт сам: техники применяются по кругу слотов, поэтому короткий " +
                "кулдаун одного навыка не съедает ходы остальных. Стихия техники против " +
                "стихии врага решает больше, чем сила.",
            color = Palette.muted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun TechniqueCard(
    technique: Technique,
    chosen: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Panel(modifier.heightIn(min = 150.dp).clickable(onClick = onClick), selected = chosen) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ElementChip(technique.element())
                Text(
                    "КД ${technique.cooldownTurns()}",
                    color = Palette.muted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text(
                technique.name(),
                color = if (chosen) Palette.gold else Palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(techniqueSummary(technique), color = Palette.text, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace)
            Text(technique.description(), color = Palette.muted, fontSize = 10.sp,
                lineHeight = 14.sp, maxLines = 3, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CharmCard(
    charm: Charm,
    chosen: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Panel(modifier.heightIn(min = 118.dp).clickable(onClick = onClick), selected = chosen) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                charm.name(),
                color = if (chosen) Palette.gold else Palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text("+${charm.magnitude()}%", color = Palette.muted, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace)
            Text(charm.description(), color = Palette.muted, fontSize = 10.sp,
                lineHeight = 14.sp, maxLines = 3, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun techniqueSummary(technique: Technique): String {
    val parts = mutableListOf<String>()
    if (technique.damagePercent() > 0) {
        parts += if (technique.hits() > 1) {
            "${technique.damagePercent()}%×${technique.hits()}"
        } else {
            "${technique.damagePercent()}%"
        }
    }
    if (technique.healPercent() > 0) {
        parts += "лечение ${technique.healPercent()}%"
    }
    technique.status()?.let { status ->
        parts += "${statusLabel(status.kind().name)} ${status.turns()} х."
    }
    return parts.joinToString(" · ")
}
