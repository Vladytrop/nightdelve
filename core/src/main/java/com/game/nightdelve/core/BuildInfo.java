package com.game.nightdelve.core;

/**
 * Сведения о сборке. Это единственный класс каркаса: доменный код
 * (бой, забег, контент) появляется только по спецификации.
 */
public record BuildInfo(String name, String version) {

    public static final BuildInfo CURRENT = new BuildInfo("Nightdelve", "0.1.0");
}
