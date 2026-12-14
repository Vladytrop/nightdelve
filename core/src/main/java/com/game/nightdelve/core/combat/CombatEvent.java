package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.StatusKind;
import com.game.nightdelve.core.element.Element;

/**
 * Событие боя. Лента событий — единственный источник правды для UI и разбора:
 * всё, что видит игрок, выводится отсюда.
 */
public sealed interface CombatEvent
        permits CombatEvent.TurnBegan, CombatEvent.TechniqueUsed, CombatEvent.DamageDealt,
        CombatEvent.Healed, CombatEvent.StatusApplied, CombatEvent.BurnTicked,
        CombatEvent.ShieldAbsorbed, CombatEvent.UnitDefeated, CombatEvent.BattleEnded {

    /**
     * Начало хода юнита. {@code action} — сквозной номер действия в бою,
     * {@code gauges} — накопленное действие каждого живого юнита на этот момент
     * (шкала 0..{@link CombatEngine#ACTION_GAUGE}). UI рисует по ним полосы,
     * поэтому игрок видит, почему быстрый юнит бьёт чаще.
     */
    record TurnBegan(int action, String actorId, String actorName,
                     java.util.Map<String, Integer> gauges) implements CombatEvent {

        public TurnBegan {
            gauges = java.util.Map.copyOf(gauges);
        }
    }

    /** Использована техника. {@code fallback} — это базовая атака вместо техники. */
    record TechniqueUsed(String actorId, String techniqueId, String techniqueName,
                         Element element, boolean fallback) implements CombatEvent {
    }

    /**
     * Урон нанесён.
     *
     * <p>{@code elementMultiplierPercent} и {@code armorPercent} — вклад стихии
     * и брони в этот удар; {@code crit} и {@code blocked} взаимоисключающие,
     * и UI показывает их прямо в ленте. Разбор боя не пересчитывает урон
     * заново: он берёт готовые числа отсюда.
     */
    record DamageDealt(String sourceId, String targetId, String techniqueId,
                       int amount, int elementMultiplierPercent, int armorPercent,
                       boolean crit, boolean blocked,
                       int targetHpAfter, int targetMaxHp) implements CombatEvent {
    }

    /** Лечение. {@code hpAfter} и {@code maxHp} нужны, чтобы увидеть перелечивание. */
    record Healed(String actorId, int amount, int hpAfter, int maxHp) implements CombatEvent {
    }

    record StatusApplied(String targetId, StatusKind kind, int turns, int magnitude)
            implements CombatEvent {
    }

    /** Горение сработало в начале хода цели. */
    record BurnTicked(String targetId, int amount, int hpAfter) implements CombatEvent {
    }

    record ShieldAbsorbed(String targetId, int absorbed) implements CombatEvent {
    }

    record UnitDefeated(String unitId, String name) implements CombatEvent {
    }

    record BattleEnded(Outcome outcome, int actions) implements CombatEvent {
    }
}
