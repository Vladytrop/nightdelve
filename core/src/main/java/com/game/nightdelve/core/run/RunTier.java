package com.game.nightdelve.core.run;

import java.util.List;
import java.util.Objects;

/**
 * Ярус спуска: несколько обычных этажей и страж в конце.
 *
 * <p>Страж — не отдельный движок боя, а тот же бой с другим врагом: больше
 * запаса HP, сильнее удар. Так ярус кончается ощутимой проверкой сборки, и для
 * неё не нужна вторая система.
 */
public record RunTier(String id, String name, int floorCount, List<String> enemyIds,
                      String guardianId) {

    public RunTier {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id яруса пуст");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name яруса пуст: " + id);
        }
        if (floorCount < 1) {
            throw new IllegalArgumentException("в ярусе " + id + " нет этажей");
        }
        if (enemyIds == null || enemyIds.isEmpty()) {
            throw new IllegalArgumentException("у яруса " + id + " нет пула врагов");
        }
        if (guardianId == null || guardianId.isBlank()) {
            throw new IllegalArgumentException("у яруса " + id + " нет стража");
        }
        Objects.requireNonNull(enemyIds, "enemyIds");
        enemyIds = List.copyOf(enemyIds);
    }
}
