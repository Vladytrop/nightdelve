package com.game.nightdelve.ui

import com.game.nightdelve.core.combat.CombatEvent
import com.game.nightdelve.core.content.Charm
import com.game.nightdelve.core.content.ContentLibrary
import com.game.nightdelve.core.content.HeroPath
import com.game.nightdelve.core.content.StatusKind
import com.game.nightdelve.core.content.Technique
import com.game.nightdelve.core.run.DelveRun
import com.game.nightdelve.core.run.RewardOffer
import com.game.nightdelve.core.run.RunState
import java.util.Locale

/** Состояние экрана. Забег — это несколько экранов одного спуска. */
sealed interface Screen {
    data object Setup : Screen
    data class Delve(val state: RunState) : Screen
    data class Battle(val before: RunState, val fight: DelveRun.Fight) : Screen
    data class Reward(val state: RunState, val offer: RewardOffer) : Screen
    data class Summary(val state: RunState, val lastFight: DelveRun.Fight?) : Screen
}

/** Кадр боя: HP, лента, статусы и последний действующий юнит. */
data class Frame(
    val hp: Map<String, Int>,
    val feed: List<String>,
    val lastTechniqueId: String?,
    val lastActorId: String?,
    val statuses: Map<String, Set<StatusKind>>,
    val gauges: Map<String, Int>,
    val finished: Boolean,
)

/**
 * Проигрывает ленту событий до позиции [upTo]. UI показывает ровно то, что
 * посчитал движок: HP и статусы берутся из событий, а не пересчитываются заново.
 *
 * <p>Статусы повторяют правила движка: длительность уменьшается в начале
 * собственного хода юнита, щит тратится поглощённым уроном.
 */
fun replay(
    events: List<CombatEvent>,
    upTo: Int,
    startHp: Map<String, Int>,
    names: Map<String, String>,
): Frame {
    val hp = startHp.toMutableMap()
    val feed = ArrayList<String>()
    val turns = mutableMapOf<String, MutableMap<StatusKind, Int>>()
    val shields = mutableMapOf<String, Int>()
    val gauges = mutableMapOf<String, Int>()
    var lastTechnique: String? = null
    var lastActor: String? = null
    var finished = false

    for (i in 0 until upTo.coerceAtMost(events.size)) {
        when (val event = events[i]) {
            is CombatEvent.TurnBegan -> {
                lastActor = event.actorId()
                gauges.clear()
                gauges.putAll(event.gauges())
                val own = turns[event.actorId()]
                if (own != null) {
                    val iterator = own.entries.iterator()
                    while (iterator.hasNext()) {
                        val entry = iterator.next()
                        if (entry.value <= 1) {
                            iterator.remove()
                        } else {
                            entry.setValue(entry.value - 1)
                        }
                    }
                }
            }
            is CombatEvent.UnitDefeated -> {
                hp[event.unitId()] = 0
                turns.remove(event.unitId())
                shields.remove(event.unitId())
                feed += "${event.name()} погиб"
            }
            is CombatEvent.DamageDealt -> {
                hp[event.targetId()] = event.targetHpAfter()
                val multiplier = String.format(Locale.ROOT, "%.2f", event.elementMultiplierPercent() / 100.0)
                // Крит и блок взаимоисключающие: движок уже решил, что случилось.
                val tag = when {
                    event.crit() -> " · крит"
                    event.blocked() -> " · блок"
                    else -> ""
                }
                feed += "  ${event.amount()} урона (×$multiplier)$tag"
            }
            is CombatEvent.Healed -> {
                hp[event.actorId()] = event.hpAfter()
                if (event.amount() > 0) {
                    feed += "  лечение ${event.amount()}"
                }
            }
            is CombatEvent.BurnTicked -> {
                hp[event.targetId()] = event.hpAfter()
                feed += "  горение ${event.amount()}"
            }
            is CombatEvent.ShieldAbsorbed -> {
                val left = (shields[event.targetId()] ?: 0) - event.absorbed()
                if (left > 0) {
                    shields[event.targetId()] = left
                } else {
                    shields.remove(event.targetId())
                }
                feed += "  щит поглотил ${event.absorbed()}"
            }
            is CombatEvent.StatusApplied -> {
                if (event.kind() == StatusKind.SHIELD) {
                    shields[event.targetId()] = (shields[event.targetId()] ?: 0) + event.magnitude()
                } else {
                    turns.getOrPut(event.targetId()) { mutableMapOf() }[event.kind()] = event.turns()
                }
                feed += "  ${statusLabel(event.kind().name)}"
            }
            is CombatEvent.TechniqueUsed -> {
                val actor = names[event.actorId()] ?: event.actorId()
                val suffix = if (event.fallback()) " (базовый удар)" else ""
                feed += "$actor — ${event.techniqueName()}$suffix"
                lastTechnique = event.techniqueId()
            }
            is CombatEvent.BattleEnded -> finished = true
        }
    }

    val statuses = (turns.keys + shields.keys).associateWith { id ->
        buildSet {
            turns[id]?.keys?.let { addAll(it) }
            if ((shields[id] ?: 0) > 0) add(StatusKind.SHIELD)
        }
    }

    return Frame(hp, feed.takeLast(60), lastTechnique, lastActor, statuses, gauges, finished)
}

/** Характеристики героя с учётом амулетов — до боя. */
data class HeroStats(val maxHp: Int, val attack: Int, val defense: Int, val speed: Int)

fun heroStats(path: HeroPath, charms: List<Charm>): HeroStats {
    val profile = path.profile()
    val hpBonus = charms.filter { it.kind().name == "MAX_HP" }.sumOf { it.magnitude() }
    val speedBonus = charms.filter { it.kind().name == "SPEED" }.sumOf { it.magnitude() }
    return HeroStats(
        maxHp = profile.maxHp() + profile.maxHp() * hpBonus / 100,
        attack = profile.attack(),
        defense = profile.defense(),
        speed = profile.speed() + profile.speed() * speedBonus / 100,
    )
}
