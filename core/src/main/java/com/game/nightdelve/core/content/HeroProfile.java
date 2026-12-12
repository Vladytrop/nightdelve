package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;
import java.util.Objects;

/** Базовый профиль героя до применения амулетов. */
public record HeroProfile(
        String id,
        String name,
        String description,
        Element element,
        int maxHp,
        int attack,
        int defense,
        int speed,
        int basicAttackPower) {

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
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new IllegalArgumentException(field + " должен быть положительным: " + value);
        }
    }
}
