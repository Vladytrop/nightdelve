package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.Combatant.Edge;
import com.game.nightdelve.core.element.Element;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверки расчёта удара: порядок шагов, полы и правила треугольника
 * крит/точность/блок. Числа простые, чтобы ошибку было видно без калькулятора.
 */
class DamageMathTest {

    @Test
    void equalAttackAndDefenseHalvesTheHit() {
        Combatant attacker = unit("a", 100, 0);
        Combatant target = unit("b", 100, 100);

        DamageMath.Strike strike = DamageMath.strike(attacker, target, 100, 100, 0, 99, 99);

        assertThat(strike.armorPercent()).isEqualTo(50);
        assertThat(strike.amount()).isEqualTo(50);
    }

    @Test
    void armorGrowsWithAttackWithoutReachingFull() {
        assertThat(DamageMath.armorPercent(100, 0)).isEqualTo(100);
        assertThat(DamageMath.armorPercent(100, 100)).isEqualTo(50);
        assertThat(DamageMath.armorPercent(200, 100)).isEqualTo(66);
    }

    @Test
    void blockRemovesCritAndCutsDamageByAtLeastThird() {
        Combatant attacker = unit("a", 100, 0, new Edge(100, 100, 0, 0, 0));
        Combatant target = unit("b", 100, 0, new Edge(0, 0, 0, 50, 0));

        DamageMath.Strike strike = DamageMath.strike(attacker, target, 100, 100, 0, 0, 0);

        assertThat(strike.blocked()).isTrue();
        assertThat(strike.crit()).isFalse();
        assertThat(strike.amount()).isEqualTo(66);
    }

    @Test
    void critMultipliesAndNeverGoesBelowFloor() {
        Combatant attacker = unit("a", 100, 0, new Edge(100, 0, 0, 0, 0));
        Combatant target = unit("b", 100, 0);

        DamageMath.Strike strike = DamageMath.strike(attacker, target, 100, 100, 0, 99, 0);

        assertThat(strike.crit()).isTrue();
        assertThat(strike.amount()).isEqualTo(150);
        assertThat(DamageMath.critMultiplierPercent(attacker, target))
                .isGreaterThanOrEqualTo(DamageMath.MIN_CRIT_PERCENT);
    }

    @Test
    void resistanceLowersCritChanceAndMultiplier() {
        Combatant attacker = unit("a", 100, 0, new Edge(30, 40, 0, 0, 0));
        Combatant target = unit("b", 100, 0, new Edge(0, 0, 0, 0, 25));

        assertThat(DamageMath.critChancePercent(attacker, target)).isEqualTo(5);
        assertThat(DamageMath.critMultiplierPercent(attacker, target)).isEqualTo(165);
    }

    @Test
    void accuracyLowersBlockChanceAndChanceIsCapped() {
        Combatant attacker = unit("a", 100, 0, new Edge(0, 0, 20, 0, 0));
        Combatant target = unit("b", 100, 0, new Edge(0, 0, 0, 40, 0));

        assertThat(DamageMath.blockChancePercent(attacker, target)).isEqualTo(20);

        Combatant heavy = unit("c", 100, 0, new Edge(0, 0, 0, 100, 0));
        assertThat(DamageMath.blockChancePercent(attacker, heavy))
                .isEqualTo(DamageMath.MAX_CHANCE_PERCENT);
    }

    @Test
    void hitNeverReachesZeroEvenAgainstHugeDefense() {
        Combatant attacker = unit("a", 1, 0);
        Combatant target = unit("b", 100_000, 100_000);

        DamageMath.Strike strike = DamageMath.strike(attacker, target, 1, 100, 0, 99, 99);

        assertThat(strike.amount()).isGreaterThanOrEqualTo(1);
    }

    private static Combatant unit(String id, int attack, int defense) {
        return unit(id, attack, defense, Edge.NONE);
    }

    private static Combatant unit(String id, int attack, int defense, Edge edge) {
        return new Combatant(id, id, true, Element.FIRE, 1000, 1000, attack, defense, 100,
                100, List.of(), List.of(), Map.of(), List.of(), 0, 0, 0, edge);
    }
}
