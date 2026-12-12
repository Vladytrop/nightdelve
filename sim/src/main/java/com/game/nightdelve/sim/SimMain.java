package com.game.nightdelve.sim;

import com.game.nightdelve.core.BuildInfo;
import java.util.SplittableRandom;

/**
 * Точка входа headless-симулятора.
 *
 * <p>Пока это только проверка каркаса: печатает окружение и несколько чисел,
 * порождённых seeded-генератором. Одинаковый seed обязан давать одинаковый
 * вывод — это первый инвариант проекта (см. constitution, п.2).
 *
 * <p>Запуск: {@code gradlew :sim:run --args="42"}
 */
public final class SimMain {

    private SimMain() {
    }

    public static void main(String[] args) {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 42L;

        System.out.printf("%s %s (Java %s)%n",
                BuildInfo.CURRENT.name(), BuildInfo.CURRENT.version(), System.getProperty("java.version"));
        System.out.println("seed = " + seed);

        SplittableRandom random = new SplittableRandom(seed);
        StringBuilder rolls = new StringBuilder("rolls =");
        for (int i = 0; i < 5; i++) {
            rolls.append(' ').append(1 + random.nextInt(6));
        }
        System.out.println(rolls);
    }
}
