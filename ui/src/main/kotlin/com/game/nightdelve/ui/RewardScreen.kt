package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.Loadout
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.run.RewardCard
import com.game.nightdelve.core.run.RewardOffer
import com.game.nightdelve.core.run.RunState

/**
 * Экран награды: три карты и честный выбор, куда встанет техника.
 * Карты приходят из `core` с готовым текстом, экран только показывает разницу.
 */
@Composable
fun RewardScreen(
    content: ContentLibrary,
    state: RunState,
    offer: RewardOffer,
    onClaim: (cardIndex: Int, slot: Int) -> Unit,
) {
    var selected by remember(offer) { mutableStateOf(0) }
    var slot by remember(offer) { mutableStateOf(0) }
    val card = offer.cards()[selected]

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Этаж ${offer.floor()} пройден", color = Palette.gold, fontSize = 26.sp,
                fontWeight = FontWeight.Bold)
            Text(
                "Выбери одну карту. Она подействует со следующего этажа.",
                color = Palette.muted,
                fontSize = 13.sp,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            offer.cards().forEachIndexed { index, reward ->
                RewardCardView(
                    content = content,
                    card = reward,
                    selected = index == selected,
                    modifier = Modifier.weight(1f),
                    onClick = { selected = index; slot = 0 },
                )
            }
        }

        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Что изменится", color = Palette.text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(consequence(card, state, slot), color = Palette.muted, fontSize = 13.sp)

                when (card.kind()) {
                    RewardCard.RewardKind.TECHNIQUE -> {
                        Text(
                            "Слот техники",
                            color = Palette.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SlotPicker(
                            labels = state.loadout().techniques().map { it.name() },
                            selected = slot,
                            onSelect = { slot = it },
                        )
                    }
                    RewardCard.RewardKind.CHARM -> {
                        if (state.loadout().charms().size >= Loadout.CHARM_SLOTS) {
                            Text(
                                "Слот пассивки под замену",
                                color = Palette.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            SlotPicker(
                                labels = state.loadout().charms().map { it.name() },
                                selected = slot,
                                onSelect = { slot = it },
                            )
                        }
                    }
                    RewardCard.RewardKind.HEAL -> Unit
                }
            }
        }

        Button(
            onClick = { onClaim(selected, slot) },
            colors = ButtonDefaults.buttonColors(
                containerColor = Palette.gold,
                contentColor = Palette.background,
            ),
        ) { Text("Взять награду", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun RewardCardView(
    content: ContentLibrary,
    card: RewardCard,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Panel(modifier.heightIn(min = 190.dp).clickable(onClick = onClick), selected = selected) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(kindLabel(card.kind()), color = Palette.gold, fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold)
                if (card.kind() == RewardCard.RewardKind.TECHNIQUE) {
                    val technique = content.technique(card.id()).orElse(null)
                    if (technique != null) {
                        ElementChip(technique.element())
                    }
                }
            }
            Text(card.title(), color = if (selected) Palette.gold else Palette.text,
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(card.description(), color = Palette.muted, fontSize = 11.sp,
                lineHeight = 15.sp)
            if (card.kind() == RewardCard.RewardKind.TECHNIQUE) {
                val technique = content.technique(card.id()).orElse(null)
                if (technique != null) {
                    Text(
                        "урон ${technique.damagePercent()}% · КД ${technique.cooldownTurns()}",
                        color = Palette.text,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotPicker(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (index == selected) Palette.surfaceRaised else Palette.background)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${index + 1}",
                    color = if (index == selected) Palette.gold else Palette.muted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    label,
                    color = if (index == selected) Palette.text else Palette.muted,
                    fontSize = 10.sp,
                    maxLines = 2,
                )
            }
        }
    }
}

private fun kindLabel(kind: RewardCard.RewardKind): String = when (kind) {
    RewardCard.RewardKind.TECHNIQUE -> "ТЕХНИКА"
    RewardCard.RewardKind.CHARM -> "ПАССИВКА"
    RewardCard.RewardKind.HEAL -> "ОТДЫХ"
}

/** Что именно произойдёт от выбора: текст собирается из состояния, а не из догадок. */
private fun consequence(card: RewardCard, state: RunState, slot: Int): String = when (card.kind()) {
    RewardCard.RewardKind.TECHNIQUE -> {
        val current = state.loadout().techniques().getOrNull(slot)
        if (current == null) {
            "Техника встанет в слот ${slot + 1}."
        } else {
            "«${card.title()}» встанет в слот ${slot + 1} вместо «${current.name()}»."
        }
    }
    RewardCard.RewardKind.CHARM -> {
        if (state.loadout().charms().size < Loadout.CHARM_SLOTS) {
            "«${card.title()}» займёт свободный слот пассивки."
        } else {
            val current = state.loadout().charms().getOrNull(slot)
            "«${card.title()}» заменит «${current?.name() ?: "пассивку"}»."
        }
    }
    RewardCard.RewardKind.HEAL -> {
        "Лечение на ${card.magnitude()}% запаса HP; выше максимума не поднимется."
    }
}
