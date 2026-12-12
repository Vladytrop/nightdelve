package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.Technique;

import java.util.List;
import java.util.Objects;

/**
 * Сборка игрока: ровно 4 техники и 2 амулета. Неверная сборка не создаётся —
 * UI не может запустить бой с дырявым набором.
 */
public record Loadout(List<Technique> techniques, List<Charm> charms) {

    public static final int TECHNIQUE_SLOTS = 4;
    public static final int CHARM_SLOTS = 2;

    public Loadout {
        Objects.requireNonNull(techniques, "techniques");
        Objects.requireNonNull(charms, "charms");
        techniques = List.copyOf(techniques);
        charms = List.copyOf(charms);
        if (techniques.size() != TECHNIQUE_SLOTS) {
            throw new IllegalArgumentException(
                    "нужно ровно " + TECHNIQUE_SLOTS + " техник, получено " + techniques.size());
        }
        if (charms.size() != CHARM_SLOTS) {
            throw new IllegalArgumentException(
                    "нужно ровно " + CHARM_SLOTS + " амулета, получено " + charms.size());
        }
        if (techniques.stream().map(Technique::id).distinct().count() != TECHNIQUE_SLOTS) {
            throw new IllegalArgumentException("техники в сборке повторяются");
        }
        if (charms.stream().map(Charm::id).distinct().count() != CHARM_SLOTS) {
            throw new IllegalArgumentException("амулеты в сборке повторяются");
        }
    }
}
