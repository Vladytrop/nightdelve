package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.DamageDealt;
import com.game.nightdelve.core.combat.CombatEvent.Healed;
import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Разбор боя по ленте событий: что наносило урон, чем сборка промахнулась
 * по защите, сколько ударов вышло критом, а сколько было заблокировано.
 *
 * <p>Разбор не пересчитывает урон: все числа уже посчитаны в ленте. Иначе
 * экран итога и движок разошлись бы в ту же минуту, когда поменяется формула.
 */
public record BattleAnalysis(
        Map<String, Integer> damageByTechnique,
        Map<String, String> techniqueNames,
        int actions,
        int fallbackAttacks,
        int wastedHeals,
        int advantageHits,
        int disadvantageHits,
        int critHits,
        int blockedHits,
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
        int crits = 0;
        int blocked = 0;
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
                        // Урон в разборе подписан названием техники, поэтому
                        // имя кладём и здесь: обычный удар не имеет события
                        // TechniqueUsed с человеческим названием.
                        names.putIfAbsent(hit.techniqueId(), hit.techniqueId());
                        damage.merge(hit.techniqueId(), hit.amount(), Integer::sum);
                        dealt += hit.amount();
                        if (hit.crit()) {
                            crits++;
                        }
                        if (hit.blocked()) {
                            blocked++;
                        }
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
                wastedHeals, advantage, disadvantage, crits, blocked, dealt, taken);
    }

    /** Доля урона техники в общем уроне героя, в процентах. */
    public int sharePercent(String techniqueId) {
        if (damageDealt <= 0) {
            return 0;
        }
        int value = damageByTechnique.getOrDefault(techniqueId, 0);
        return value * 100 / damageDealt;
    }
}
