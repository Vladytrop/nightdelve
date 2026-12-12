package com.game.nightdelve.core.content;

import java.util.Objects;

/**
 * Амулет — пассивный эффект, который игрок выбирает до боя.
 *
 * @param magnitude величина в процентах (смысл зависит от {@link CharmKind})
 */
public record Charm(String id, String name, String description, CharmKind kind, int magnitude) {

    public Charm {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id амулета пуст");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name амулета пуст: " + id);
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(kind, "kind");
        if (magnitude < 1) {
            throw new IllegalArgumentException("magnitude < 1 у амулета " + id);
        }
    }

    /** Что именно делает амулет. */
    public enum CharmKind {

        /** Вампиризм: лечит на {@code magnitude}% нанесённого урона. */
        LIFESTEAL,

        /** Запас HP: увеличивает максимум HP на {@code magnitude}%. */
        MAX_HP,

        /** Скорость: увеличивает скорость на {@code magnitude}%. */
        SPEED,

        /** Ярость: при HP ниже 40% урон растёт на {@code magnitude}%. */
        LOW_HP_DAMAGE
    }
}
