package com.game.nightdelve.core.element;

/**
 * Стихии и стихийный треугольник: Огонь > Ветер > Вода > Огонь.
 *
 * <p>Множители хранятся в процентах, чтобы весь расчёт урона оставался целочисленным.
 */
public enum Element {

    FIRE("Огонь"),
    WIND("Ветер"),
    WATER("Вода");

    private final String displayName;

    Element(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    /** Стихия, которую эта стихия побеждает. */
    public Element beats() {
        return switch (this) {
            case FIRE -> WIND;
            case WIND -> WATER;
            case WATER -> FIRE;
        };
    }

    /** Множитель урона в процентах: 130 при преимуществе, 75 при невыгодной стихии, иначе 100. */
    public int multiplierPercentAgainst(Element target) {
        if (beats() == target) {
            return 130;
        }
        return target.beats() == this ? 75 : 100;
    }
}
