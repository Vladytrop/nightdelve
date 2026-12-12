package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;
import java.util.List;
import java.util.Objects;

/**
 * Враг MVP. Набор техник задаётся идентификаторами и разрешается библиотекой
 * контента при загрузке, чтобы ошибка в JSON всплывала до боя.
 */
public record EnemyTemplate(
        String id,
        String name,
        String description,
        Element element,
        int maxHp,
        int attack,
        int defense,
        int speed,
        int basicAttackPower,
        List<String> techniqueIds) {

    public EnemyTemplate {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id врага пуст");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name врага пуст");
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(element, "element");
        requirePositive(maxHp, "maxHp");
        requirePositive(attack, "attack");
        requirePositive(defense, "defense");
        requirePositive(speed, "speed");
        requirePositive(basicAttackPower, "basicAttackPower");
        if (techniqueIds == null || techniqueIds.isEmpty()) {
            throw new IllegalArgumentException("у врага " + id + " нет техник");
        }
        techniqueIds = List.copyOf(techniqueIds);
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new IllegalArgumentException(field + " должен быть положительным: " + value);
        }
    }
}
