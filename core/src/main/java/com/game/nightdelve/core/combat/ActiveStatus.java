package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.StatusKind;
import java.util.Objects;

/**
 * Статус на юните. Длительность считается в собственных ходах цели.
 *
 * @param magnitude урон горения, процент замедления или запас щита
 */
public record ActiveStatus(StatusKind kind, int turnsLeft, int magnitude) {

    public ActiveStatus {
        Objects.requireNonNull(kind, "kind");
        if (turnsLeft < 0) {
            throw new IllegalArgumentException("turnsLeft < 0");
        }
        if (magnitude < 1) {
            throw new IllegalArgumentException("magnitude < 1");
        }
    }

    public ActiveStatus tickDown() {
        return new ActiveStatus(kind, turnsLeft - 1, magnitude);
    }

    public ActiveStatus withMagnitude(int newMagnitude) {
        return new ActiveStatus(kind, turnsLeft, Math.max(0, newMagnitude));
    }
}
