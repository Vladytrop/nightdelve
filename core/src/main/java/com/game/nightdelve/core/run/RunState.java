package com.game.nightdelve.core.run;

import com.game.nightdelve.core.combat.Loadout;
import com.game.nightdelve.core.content.HeroPath;
import com.game.nightdelve.core.run.RewardCard.RewardKind;

import java.util.List;

/**
 * Состояние спуска — неизменяемое значение. Шаг забега возвращает новое
 * состояние, поэтому UI может показать любой момент, а повтор с тем же seed
 * даёт тот же спуск.
 *
 * @param path  выбранный путь: из него берутся HP, стихия и максимум запаса
 * @param floor номер этажа, на который предстоит спуститься; после победы на
 *              последнем этаже он остаётся последним и фаза становится
 *              {@link RunPhase#VICTORIOUS}
 * @param hp    текущий запас HP, который переносится в следующий бой
 */
public record RunState(long seed, HeroPath path, int floor, int hp, Loadout loadout,
                       RunPhase phase, List<RewardCard> taken) {

    public RunState {
        if (path == null) {
            throw new IllegalArgumentException("у забега нет пути");
        }
        if (floor < 1) {
            throw new IllegalArgumentException("этаж меньше первого: " + floor);
        }
        if (hp < 0) {
            throw new IllegalArgumentException("HP меньше нуля: " + hp);
        }
        if (loadout == null) {
            throw new IllegalArgumentException("у забега нет сборки");
        }
        if (phase == null) {
            throw new IllegalArgumentException("у забега нет фазы");
        }
        taken = List.copyOf(taken);
    }

    /** Спуск идёт: можно сражаться или выбирать награду. */
    public boolean active() {
        return phase == RunPhase.DELVING || phase == RunPhase.REWARD;
    }

    /** Новая сборка при том же прогрессе. */
    public RunState withLoadout(Loadout next) {
        return new RunState(seed, path, floor, hp, next, phase, taken);
    }

    /** Следующий этаж начинается с этим запасом HP. */
    public RunState advance(int nextFloor, int nextHp) {
        return new RunState(seed, path, nextFloor, nextHp, loadout, RunPhase.DELVING, taken);
    }

    /** Итог спуска: победа или смерть, дальше этажей нет. */
    public RunState finish(RunPhase endPhase, int finalHp) {
        if (endPhase == RunPhase.DELVING || endPhase == RunPhase.REWARD) {
            throw new IllegalArgumentException("спуск не может закончиться фазой " + endPhase);
        }
        return new RunState(seed, path, floor, finalHp, loadout, endPhase, taken);
    }

    /** Запоминает полученную карту — для экрана итога. */
    public RunState withTaken(RewardCard card, RunPhase nextPhase) {
        List<RewardCard> next = new java.util.ArrayList<>(taken);
        next.add(card);
        return new RunState(seed, path, floor, hp, loadout, nextPhase, next);
    }

    public boolean hasCard(RewardKind kind) {
        return taken.stream().anyMatch(c -> c.kind() == kind);
    }
}
