package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.Technique;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Сборка перед боем: четыре активные техники и четыре пассивки.
 *
 * <p>Порядок техник — часть сборки, а не подсказка движку: боец применяет
 * первую готовую сверху вниз. Поэтому {@link #withTechnique} сохраняет позицию,
 * а не кладёт новую технику в конец.
 */
public record Loadout(List<Technique> techniques, List<Charm> charms) {

    public static final int TECHNIQUE_SLOTS = 4;
    public static final int CHARM_SLOTS = 4;

    public Loadout {
        Objects.requireNonNull(techniques, "techniques");
        Objects.requireNonNull(charms, "charms");
        techniques = List.copyOf(techniques);
        charms = List.copyOf(charms);
        if (techniques.size() != TECHNIQUE_SLOTS) {
            throw new IllegalArgumentException(
                    "нужно ровно " + TECHNIQUE_SLOTS + " техник, передано " + techniques.size());
        }
        if (charms.size() > CHARM_SLOTS) {
            throw new IllegalArgumentException(
                    "пассивок не больше " + CHARM_SLOTS + ", передано " + charms.size());
        }
        if (techniques.stream().map(Technique::id).distinct().count() != TECHNIQUE_SLOTS) {
            throw new IllegalArgumentException("техники в сборке повторяются");
        }
        if (charms.stream().map(Charm::id).distinct().count() != charms.size()) {
            throw new IllegalArgumentException("пассивки в сборке повторяются");
        }
    }

    /** Сборка без пассивок: старт забега, награды добирают их по ходу. */
    public static Loadout bare(List<Technique> techniques) {
        return new Loadout(techniques, List.of());
    }

    /** Ставит технику в слот, вытесняя прежнюю. Позиция сохраняется. */
    public Loadout withTechnique(int slot, Technique technique) {
        if (slot < 0 || slot >= TECHNIQUE_SLOTS) {
            throw new IllegalArgumentException("слот техники вне 0.." + (TECHNIQUE_SLOTS - 1));
        }
        Objects.requireNonNull(technique, "technique");
        List<Technique> next = new ArrayList<>(techniques);
        next.set(slot, technique);
        return new Loadout(next, charms);
    }

    /** Добавляет пассивку, если есть место; иначе заменяет указанную позицию. */
    public Loadout withCharm(Charm charm, int slot) {
        Objects.requireNonNull(charm, "charm");
        List<Charm> next = new ArrayList<>(charms);
        if (next.size() < CHARM_SLOTS) {
            next.add(charm);
        } else {
            if (slot < 0 || slot >= CHARM_SLOTS) {
                throw new IllegalArgumentException("слот пассивки вне 0.." + (CHARM_SLOTS - 1));
            }
            next.set(slot, charm);
        }
        return new Loadout(techniques, next);
    }

    public boolean hasTechnique(String id) {
        return techniques.stream().anyMatch(t -> t.id().equals(id));
    }

    public boolean hasCharm(String id) {
        return charms.stream().anyMatch(c -> c.id().equals(id));
    }

    public int freeCharmSlots() {
        return CHARM_SLOTS - charms.size();
    }
}
