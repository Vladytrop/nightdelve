package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;
import java.util.Objects;

/**
 * Техника героя или врага. Эффекты описаны плоскими полями, чтобы JSON оставался
 * читаемым, а валидация — в одном месте.
 *
 * @param damagePercent сила урона в процентах от атаки (0 — техника не бьёт)
 * @param hits          число ударов (каждый бьёт отдельно, со своим разбросом)
 * @param healPercent   лечение в процентах от максимума HP (0 — нет лечения)
 * @param status        накладываемый статус или {@code null}
 */
public record Technique(
        String id,
        String name,
        String description,
        Element element,
        int cooldownTurns,
        int damagePercent,
        int hits,
        int healPercent,
        StatusSpec status) {

    public Technique {
        requireText(id, "id");
        requireText(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(element, "element");
        if (cooldownTurns < 0) {
            throw new IllegalArgumentException("cooldownTurns < 0 у техники " + id);
        }
        if (damagePercent < 0) {
            throw new IllegalArgumentException("damagePercent < 0 у техники " + id);
        }
        if (hits < 1) {
            throw new IllegalArgumentException("hits < 1 у техники " + id);
        }
        if (healPercent < 0 || healPercent > 100) {
            throw new IllegalArgumentException("healPercent вне 0..100 у техники " + id);
        }
        if (damagePercent == 0 && healPercent == 0 && status == null) {
            throw new IllegalArgumentException("техника " + id + " ничего не делает");
        }
    }

    /** Является ли техника лечением (нужно для выбора действия). */
    public boolean isHealing() {
        return healPercent > 0;
    }

    /** Есть ли у техники урон. */
    public boolean isDamaging() {
        return damagePercent > 0;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " не может быть пустым");
        }
    }

    /** Накладываемый статус: вид, длительность в ходах цели и величина. */
    public record StatusSpec(StatusKind kind, int turns, int magnitude) {

        public StatusSpec {
            Objects.requireNonNull(kind, "kind");
            if (turns < 1) {
                throw new IllegalArgumentException("длительность статуса < 1: " + kind);
            }
            if (magnitude < 1) {
                throw new IllegalArgumentException("величина статуса < 1: " + kind);
            }
        }
    }
}
