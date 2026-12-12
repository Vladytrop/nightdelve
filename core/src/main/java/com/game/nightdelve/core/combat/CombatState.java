package com.game.nightdelve.core.combat;

import java.util.List;
import java.util.Optional;

/**
 * Полное состояние боя: участники, счётчик действий, генератор и исход.
 * Неизменяемо; каждый шаг возвращает новое состояние.
 *
 * @param actionLimit максимальное число действий; по исчерпании — поражение
 */
public record CombatState(
        long seed,
        Rng rng,
        List<Combatant> combatants,
        int actions,
        int actionLimit,
        Outcome outcome) {

    public static final int DEFAULT_ACTION_LIMIT = 60;

    public CombatState {
        java.util.Objects.requireNonNull(rng, "rng");
        combatants = List.copyOf(combatants);
        if (combatants.size() < 2) {
            throw new IllegalArgumentException("в бою должно быть минимум двое");
        }
    }

    public static CombatState start(long seed, Combatant hero, Combatant enemy) {
        return new CombatState(seed, Rng.of(seed), List.of(hero, enemy), 0,
                DEFAULT_ACTION_LIMIT, null);
    }

    public static CombatState start(long seed, Combatant hero, Combatant enemy, int actionLimit) {
        return new CombatState(seed, Rng.of(seed), List.of(hero, enemy), 0, actionLimit, null);
    }

    public boolean finished() {
        return outcome != null;
    }

    public Combatant unit(String id) {
        return combatants.stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("нет юнита " + id));
    }

    public Optional<Combatant> hero() {
        return combatants.stream().filter(Combatant::hero).findFirst();
    }

    public Optional<Combatant> opponentOf(String id) {
        return combatants.stream().filter(c -> !c.id().equals(id)).findFirst();
    }

    public CombatState withUnit(Combatant updated) {
        List<Combatant> next = combatants.stream()
                .map(c -> c.id().equals(updated.id()) ? updated : c)
                .toList();
        return new CombatState(seed, rng, next, actions, actionLimit, outcome);
    }

    public CombatState withUnitAndRng(Combatant updated, Rng nextRng) {
        List<Combatant> next = combatants.stream()
                .map(c -> c.id().equals(updated.id()) ? updated : c)
                .toList();
        return new CombatState(seed, nextRng, next, actions, actionLimit, outcome);
    }

    public CombatState advanceAction() {
        return new CombatState(seed, rng, combatants, actions + 1, actionLimit, outcome);
    }

    public CombatState withOutcome(Outcome newOutcome) {
        return new CombatState(seed, rng, combatants, actions, actionLimit, newOutcome);
    }

    public CombatState withRng(Rng nextRng) {
        return new CombatState(seed, nextRng, combatants, actions, actionLimit, outcome);
    }
}
