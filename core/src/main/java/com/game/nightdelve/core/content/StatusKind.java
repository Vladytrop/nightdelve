package com.game.nightdelve.core.content;

/** Виды статусов, доступные в MVP. */
public enum StatusKind {

    /** Горение: в начале своего хода цель получает {@code magnitude} урона. */
    BURN("Горение"),

    /** Замедление: скорость цели снижается на {@code magnitude} процентов. */
    SLOW("Замедление"),

    /** Щит: поглощает до {@code magnitude} урона, затем исчезает. */
    SHIELD("Щит");

    private final String displayName;

    StatusKind(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
