package com.game.nightdelve.core.content;

import com.game.nightdelve.core.combat.Combatant.Edge;
import com.game.nightdelve.core.element.Element;
import java.util.List;
import java.util.Objects;

/**
 * Враг. Техники задаются идентификаторами и разрешаются библиотекой контента при
 * загрузке, чтобы ошибка в JSON всплывала во время загрузки, а не в бою.
 *
 * <p>Поля крита, точности и блока необязательны: отсутствующее значение — ноль.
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
        List<String> techniqueIds,
        int critRate,
        int critDamage,
        int accuracy,
        int blockRate,
        int critResistance) {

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
        edge();
    }

    /** Удобный конструктор для тестов: без боевых характеристик. */
    public EnemyTemplate(String id, String name, String description, Element element,
                         int maxHp, int attack, int defense, int speed, int basicAttackPower,
                         List<String> techniqueIds) {
        this(id, name, description, element, maxHp, attack, defense, speed, basicAttackPower,
                techniqueIds, 0, 0, 0, 0, 0);
    }

    /** Боевые характеристики вне урона. */
    public Edge edge() {
        return new Edge(critRate, critDamage, accuracy, blockRate, critResistance);
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new IllegalArgumentException(field + " должен быть положительным: " + value);
        }
    }
}
