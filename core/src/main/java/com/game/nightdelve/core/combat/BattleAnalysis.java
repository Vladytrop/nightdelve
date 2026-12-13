package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.DamageDealt;
import com.game.nightdelve.core.combat.CombatEvent.Healed;
import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Разбор боя по ленте событий: что нанесло урон, где сборка промахнулась
 * по стихии, сколько ходов ушло на базовые удары.
 *
 * <p>Считается отдельно от движка, поэтому разбор можно пересчитать для любого
 * сохранённого лога и покрыть собственными тестами.
 */
public record BattleAnalysis(
        Map<String, Integer> damageByTechnique,
        Map<String, String> techniqueNames,
        int actions,
        int fallbackAttacks,
        int wastedHeals,
        int advantageHits,
        int disadvantageHits,
        int damageDealt,
        int damageTaken) {

    private static final int ADVANTAGE = 130;
    private static final int DISADVANTAGE = 75;

    public static BattleAnalysis of(List<CombatEvent> events, String heroId) {
        Map<String, Integer> damage = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        int actions = 0;
        int fallback = 0;
        int wastedHeals = 0;
        int advantage = 0;
        int disadvantage = 0;
        int dealt = 0;
        int taken = 0;

        for (CombatEvent event : events) {
            switch (event) {
                case TechniqueUsed used -> {
                    names.putIfAbsent(used.techniqueId(), used.techniqueName());
                    if (used.fallback()) {
                        fallback++;
                    }
                }
                case DamageDealt hit -> {
                    boolean byHero = hit.sourceId().equals(heroId);
                    if (byHero) {
                        // Разбор отвечает на вопрос «почему я проиграл», поэтому
                        // урон врага в разбивку по техникам не попадает.
                        names.putIfAbsent(hit.techniqueId(), hit.techniqueId());
                        damage.merge(hit.techniqueId(), hit.amount(), Integer::sum);
                        dealt += hit.amount();
                        if (hit.elementMultiplierPercent() == ADVANTAGE) {
                            advantage++;
                        } else if (hit.elementMultiplierPercent() == DISADVANTAGE) {
                            disadvantage++;
                        }
                    } else {
                        taken += hit.amount();
                    }
                }
                case Healed heal -> {
                    if (heal.amount() == 0) {
                        wastedHeals++;
                    }
                }
                case CombatEvent.BattleEnded ended -> actions = ended.actions();
                default -> {
                }
            }
        }

        return new BattleAnalysis(java.util.Collections.unmodifiableMap(damage),
                java.util.Collections.unmodifiableMap(names), actions, fallback,
                wastedHeals, advantage, disadvantage, dealt, taken);
    }

    /** Доля урона техники в общем нанесённом уроне, в процентах. */
    public int sharePercent(String techniqueId) {
        if (damageDealt <= 0) {
            return 0;
        }
        int value = damageByTechnique.getOrDefault(techniqueId, 0);
        return value * 100 / damageDealt;
    }
}
