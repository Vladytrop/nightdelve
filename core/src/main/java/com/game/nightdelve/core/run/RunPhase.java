package com.game.nightdelve.core.run;

/** Фаза спуска: что игрок делает прямо сейчас. */
public enum RunPhase {

    /** Идёт бой на текущем этаже. */
    DELVING("Спуск"),

    /** Этаж пройден, игрок выбирает награду. */
    REWARD("Награда"),

    /** Последний этаж пройден. */
    VICTORIOUS("Спуск пройден"),

    /** Герой погиб или бой затянулся до предела действий. */
    DEFEATED("Спуск оборван");

    private final String displayName;

    RunPhase(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
