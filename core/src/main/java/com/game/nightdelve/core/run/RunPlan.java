package com.game.nightdelve.core.run;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * План спуска: ярусы сверху вниз, сколько этажей в каждом и кто стоит стражем.
 *
 * <p>План — данные из `run.json`. Код знает только правило «последний этаж
 * яруса — страж»; сколько ярусов, этажей и кто враги, решает контент.
 */
public record RunPlan(List<RunTier> tiers, int healPercent) {

    public RunPlan {
        if (tiers == null || tiers.isEmpty()) {
            throw new IllegalArgumentException("план спуска без ярусов");
        }
        tiers = List.copyOf(tiers);
        if (healPercent < 1 || healPercent > 100) {
            throw new IllegalArgumentException("healPercent вне 1..100: " + healPercent);
        }
        Set<String> ids = new HashSet<>();
        for (RunTier tier : tiers) {
            if (!ids.add(tier.id())) {
                throw new IllegalArgumentException("ярус повторяется: " + tier.id());
            }
        }
    }

    /** Сколько всего этажей в спуске. */
    public int totalFloors() {
        return tiers.stream().mapToInt(RunTier::floorCount).sum();
    }

    /** Ярус, в котором находится этаж {@code floor} (нумерация с единицы). */
    public RunTier tierOf(int floor) {
        if (floor < 1 || floor > totalFloors()) {
            throw new IllegalArgumentException("этаж " + floor + " вне 1.." + totalFloors());
        }
        int cursor = 0;
        for (RunTier tier : tiers) {
            cursor += tier.floorCount();
            if (floor <= cursor) {
                return tier;
            }
        }
        throw new IllegalStateException("не нашли ярус для этажа " + floor);
    }

    /** Номер этажа внутри своего яруса, с единицы. */
    public int floorInTier(int floor) {
        RunTier tier = tierOf(floor);
        int before = 0;
        for (RunTier candidate : tiers) {
            if (candidate.id().equals(tier.id())) {
                break;
            }
            before += candidate.floorCount();
        }
        return floor - before;
    }

    /** Номер яруса с единицы — для экрана спуска. */
    public int tierNumber(int floor) {
        RunTier tier = tierOf(floor);
        int number = 0;
        for (RunTier candidate : tiers) {
            number++;
            if (candidate.id().equals(tier.id())) {
                return number;
            }
        }
        return number;
    }

    /** Этаж — страж яруса: последний в своём ярусе. */
    public boolean isGuardianFloor(int floor) {
        return floorInTier(floor) == tierOf(floor).floorCount();
    }

    /** Все идентификаторы врагов, на которых ссылается план: для валидации. */
    public List<String> referencedEnemies() {
        List<String> ids = new ArrayList<>();
        for (RunTier tier : tiers) {
            ids.addAll(tier.enemyIds());
            ids.add(tier.guardianId());
        }
        return List.copyOf(ids);
    }
}
