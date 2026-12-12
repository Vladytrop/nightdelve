package com.game.nightdelve.core.combat;

/** Исход боя. */
public enum Outcome {

    VICTORY("Победа"),
    DEFEAT("Поражение"),
    DEFEAT_TIMEOUT("Поражение: не хватило урона за отведённые ходы");

    private final String displayName;

    Outcome(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isVictory() {
        return this == VICTORY;
    }
}
