package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.ContentLoader;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.Technique;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Инвариант проекта: одинаковый seed и сборка обязаны давать одинаковый бой.
 * Проверяется на тысяче случайных сборок, а не на одной эталонной.
 */
class DeterminismPropertyTest {

    private static final ContentLibrary CONTENT = new ContentLoader().load();
    private static final CombatEngine ENGINE = new CombatEngine();

    @Property(tries = 1000)
    void sameSeedSameLoadoutSameBattle(
            @ForAll @IntRange(min = -1000, max = 100_000) int seed) {

        Loadout loadout = loadoutFrom(seed);
        EnemyTemplate enemy = CONTENT.enemies().get(Math.floorMod(seed, CONTENT.enemies().size()));

        var first = ENGINE.resolve(CombatState.start(seed, hero(loadout), enemy(enemy), 120));
        var second = ENGINE.resolve(CombatState.start(seed, hero(loadout), enemy(enemy), 120));

        assertThat(second.events()).isEqualTo(first.events());
        assertThat(second.outcome()).isEqualTo(first.outcome());
        assertThat(second.actions()).isEqualTo(first.actions());
    }

    @Property(tries = 300)
    void battleAlwaysEndsWithinLimit(
            @ForAll @IntRange(min = 0, max = 50_000) int seed) {

        Loadout loadout = loadoutFrom(seed);
        EnemyTemplate enemy = CONTENT.enemies().get(Math.floorMod(seed, CONTENT.enemies().size()));

        var result = ENGINE.resolve(CombatState.start(seed, hero(loadout), enemy(enemy), 60));

        assertThat(result.outcome()).isNotNull();
        assertThat(result.actions()).isLessThanOrEqualTo(60);
        assertThat(result.finalState().finished()).isTrue();
    }

    /** Детерминированный выбор сборки из seed: 4 разные техники и 2 разных амулета. */
    private Loadout loadoutFrom(int seed) {
        List<Technique> all = CONTENT.techniques();
        List<Charm> charms = CONTENT.charms();
        int cursor = Math.floorMod(seed, 97);

        List<Technique> chosen = new ArrayList<>();
        int guard = 0;
        while (chosen.size() < Loadout.TECHNIQUE_SLOTS && guard < 1000) {
            Technique candidate = all.get(Math.floorMod(cursor, all.size()));
            if (chosen.stream().noneMatch(t -> t.id().equals(candidate.id()))) {
                chosen.add(candidate);
            }
            cursor += 3;
            guard++;
        }

        List<Charm> chosenCharms = new ArrayList<>();
        int cursorCharm = Math.floorMod(seed, charms.size());
        while (chosenCharms.size() < Loadout.CHARM_SLOTS) {
            Charm candidate = charms.get(cursorCharm);
            if (chosenCharms.stream().noneMatch(c -> c.id().equals(candidate.id()))) {
                chosenCharms.add(candidate);
            }
            cursorCharm = (cursorCharm + 1) % charms.size();
        }
        return new Loadout(chosen, chosenCharms);
    }

    private Combatant hero(Loadout loadout) {
        return Combatant.hero(CONTENT.hero(), loadout);
    }

    private Combatant enemy(EnemyTemplate template) {
        return Combatant.enemy(template, CONTENT.techniquesOf(template));
    }
}
