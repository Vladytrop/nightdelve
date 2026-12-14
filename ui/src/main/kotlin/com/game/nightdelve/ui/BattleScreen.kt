package com.game.nightdelve.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.combat.CombatEngine
import com.game.nightdelve.core.combat.CombatEvent
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.element.Element
import com.game.nightdelve.core.run.DelveRun
import com.game.nightdelve.core.run.RunState
import com.game.nightdelve.ui.render.SpriteSet
import kotlinx.coroutines.delay

/**
 * Бой одного этажа. Экран проигрывает готовую ленту событий и не считает
 * ничего сам: HP, криты и блоки уже решены движком.
 *
 * <p>[before] нужен для двух вещей: остаток HP на входе (раны переносятся
 * между этажами) и сборка в нижней полосе.
 */
@Composable
internal fun BattleScreen(
    content: ContentLibrary,
    before: RunState,
    fight: DelveRun.Fight,
    onDone: () -> Unit,
    sprites: SpriteSet? = null,
) {
    val result = fight.result()
    val events = result.events()
    var index by remember(fight) { mutableStateOf(0) }
    var speed by remember(fight) { mutableStateOf(1) }
    var clock by remember(fight) { mutableStateOf(0L) }
    val fx = remember(fight) { mutableStateListOf<ArenaFx>() }
    var fxKey by remember(fight) { mutableStateOf(0L) }
    var actorId by remember(fight) { mutableStateOf<String?>(null) }
    var actorAt by remember(fight) { mutableStateOf(0L) }
    var prevIndex by remember(fight) { mutableStateOf(0) }
    // Момент гибели по часам арены: от него считается клип падения.
    var heroDeadAt by remember(fight) { mutableStateOf(0L) }
    var enemyDeadAt by remember(fight) { mutableStateOf(0L) }

    val hero = remember(fight) { result.finalState().hero().orElseThrow() }
    val enemy = remember(fight) { result.finalState().opponentOf(hero.id()).orElseThrow() }
    val names = mapOf(hero.id() to hero.name(), enemy.id() to enemy.name())
    val startHp = mapOf(hero.id() to before.hp(), enemy.id() to enemy.maxHp())

    // Часы анимации: один кадровый цикл на весь экран.
    LaunchedEffect(fight) {
        while (true) {
            withFrameNanos { clock = it / 1_000_000L }
            val expired = fx.filter { clock - it.at > 1_200L }
            if (expired.isNotEmpty()) {
                fx.removeAll(expired)
            }
        }
    }

    LaunchedEffect(fight, speed) {
        while (index < events.size) {
            delay((360L / speed).coerceAtLeast(70L))
            index += 1
        }
    }

    val frame = remember(events, index) { replay(events, index, startHp, names) }

    val heroGauge by animateFloatAsState(
        targetValue = (frame.gauges[hero.id()] ?: 0) / CombatEngine.ACTION_GAUGE.toFloat(),
        animationSpec = tween(durationMillis = if (speed > 1) 90 else 260),
        label = "heroGauge",
    )
    val enemyGauge by animateFloatAsState(
        targetValue = (frame.gauges[enemy.id()] ?: 0) / CombatEngine.ACTION_GAUGE.toFloat(),
        animationSpec = tween(durationMillis = if (speed > 1) 90 else 260),
        label = "enemyGauge",
    )

    LaunchedEffect(index) {
        val now = clock
        if (index == prevIndex + 1) {
            when (val event = events.getOrNull(index - 1)) {
                is CombatEvent.TechniqueUsed -> {
                    actorId = event.actorId()
                    actorAt = now
                }
                is CombatEvent.DamageDealt -> {
                    fxKey += 1
                    fx += HitFx(now, event.targetId(), fxKey, event.amount(), event.elementMultiplierPercent())
                }
                is CombatEvent.BurnTicked -> {
                    fxKey += 1
                    fx += HitFx(now, event.targetId(), fxKey, event.amount(), 100)
                }
                is CombatEvent.Healed -> if (event.amount() > 0) {
                    fxKey += 1
                    fx += HealFx(now, event.actorId(), fxKey, event.amount())
                }
                // Гибель фиксируем по часам арены: клип падения должен начаться
                // в этот момент, а не «когда-нибудь потом».
                is CombatEvent.UnitDefeated -> if (event.unitId() == hero.id()) {
                    heroDeadAt = now
                } else {
                    enemyDeadAt = now
                }
                else -> Unit
            }
        } else if (index > prevIndex + 1) {
            // Пропуск: эффекты не плодим, просто гасим рывок. Мёртвых всё равно
            // помечаем, иначе после «Пропустить» фигура стоит как живая.
            actorId = null
            if ((frame.hp[hero.id()] ?: 1) <= 0 && heroDeadAt == 0L) heroDeadAt = now
            if ((frame.hp[enemy.id()] ?: 1) <= 0 && enemyDeadAt == 0L) enemyDeadAt = now
        }
        prevIndex = index

        if (index >= events.size) {
            // Падение длится 900 мс на 1×, а прежние 600 мс обрывали клип на
            // середине: труп уходил с экрана не осев. Держим арену, пока клип
            // не доиграет, и добавляем секунду, чтобы падение было видно и на 4×.
            val fall = 900L / speed.coerceAtLeast(1)
            delay(fall + 1_200L)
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
            Text("Этаж ${before.floor()}", color = Palette.text, fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "seed ${before.seed()}",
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

        BattleArena(
            modifier = Modifier.fillMaxWidth().weight(1f),
            heroId = hero.id(),
            heroElement = hero.element(),
            enemyId = enemy.id(),
            enemyElement = enemy.element(),
            heroStatuses = frame.statuses[hero.id()] ?: emptySet(),
            enemyStatuses = frame.statuses[enemy.id()] ?: emptySet(),
            heroGauge = heroGauge,
            enemyGauge = enemyGauge,
            fx = fx,
            clock = clock,
            actorId = actorId,
            actorAt = actorAt,
            outcome = if (frame.finished) result.outcome() else null,
            heroDead = (frame.hp[hero.id()] ?: 1) <= 0,
            enemyDead = (frame.hp[enemy.id()] ?: 1) <= 0,
            heroDeadAt = heroDeadAt,
            enemyDeadAt = enemyDeadAt,
            speed = speed,
            sprites = sprites,
        )

        UnitBar(
            name = hero.name(),
            element = hero.element(),
            hp = frame.hp[hero.id()] ?: before.hp(),
            maxHp = hero.maxHp(),
            color = Palette.wind,
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                before.loadout().techniques().forEach { technique ->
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
