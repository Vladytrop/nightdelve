package com.game.nightdelve.core.combat;

/**
 * Неизменяемый детерминированный генератор (SplitMix64).
 *
 * <p>Состояние — обычное {@code long}, поэтому генератор можно хранить внутри
 * неизменяемого состояния боя, копировать и сравнивать. Один и тот же seed
 * обязан давать одну и ту же последовательность на любой платформе.
 */
public record Rng(long state) {

    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    public static Rng of(long seed) {
        return new Rng(seed);
    }

    /** Следующее случайное 64-битное значение вместе с новым состоянием. */
    public Next nextLong() {
        long next = state + GOLDEN_GAMMA;
        long z = next;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return new Next(next, z);
    }

    /** Случайное число в диапазоне {@code [0, bound)}. */
    public Next nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive, was " + bound);
        }
        Next raw = nextLong();
        return new Next(raw.state(), Math.floorMod(raw.value(), bound));
    }

    /** Значение и новое состояние. */
    public record Next(long state, long value) {

        public int asInt() {
            return (int) value;
        }
    }
}
