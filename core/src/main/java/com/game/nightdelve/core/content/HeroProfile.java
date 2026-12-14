package com.game.nightdelve.core.content;

import com.game.nightdelve.core.combat.Combatant.Edge;
import com.game.nightdelve.core.element.Element;
import java.util.Objects;

/**
 * Профиль героя до применения амулетов.
 *
 * <p>Поля крита, точности и блока необязательны в JSON: отсутствующее значение
 * читается как ноль, то есть «без бонуса». Так старый контент остаётся
 * валидным, а новые поля включаются по мере надобности.
 */
public record HeroProfile(
        String id,
        String name,
        String description,
        Element element,
        int maxHp,
        int attack,
        int defense,
        int speed,
        int basicAttackPower,
        int critRate,
        int critDamage,
        int accuracy,
        int blockRate,
        int critResistance) {

    public HeroProfile {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id героя пуст");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name героя пуст");
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(element, "element");
        requirePositive(maxHp, "maxHp");
        requirePositive(attack, "attack");
        requirePositive(defense, "defense");
        requirePositive(speed, "speed");
        requirePositive(basicAttackPower, "basicAttackPower");
        edge();
    }

    /** Боевые характеристики вне урона, собранные в одно значение. */
    public Edge edge() {
        return new Edge(critRate, critDamage, accuracy, blockRate, critResistance);
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new IllegalArgumentException(field + " должен быть положительным: " + value);
        }
    }
}
