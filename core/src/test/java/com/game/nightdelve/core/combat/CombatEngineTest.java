package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;
import com.game.nightdelve.core.combat.CombatEvent.TurnBegan;
import com.game.nightdelve.core.combat.CombatEngine.BattleResult;
import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.ContentLoader;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.Technique;
import com.game.nightdelve.core.element.Element;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CombatEngineTest {

    private static final ContentLibrary CONTENT = new ContentLoader().load();
    private static final String HERO_ID = CONTENT.hero().id();
    private final CombatEngine engine = new CombatEngine();

    @Test
    void strongLoadoutWinsMostFights() {
        Loadout loadout = loadout("ember-slash", "gale-cut", "bone-break", "frost-lance",
                "bloodthirst", "thick-hide");

        int wins = 0;
        for (long seed = 1; seed <= 50; seed++) {
            if (fight(seed, "ash-crawler", loadout).outcome().isVictory()) {
                wins++;
            }
        }

        assertThat(wins).isBetween(25, 50);
    }

    @Test
    void sameSeedAndLoadoutGiveSameLog() {
        Loadout loadout = loadout("cinder-brand", "frost-lance", "gale-flurry", "living-water",
                "swift-step", "last-stand");

        BattleResult first = fight(777, "frost-warden", loadout);
        BattleResult second = fight(777, "frost-warden", loadout);

        assertThat(second.events()).isEqualTo(first.events());
        assertThat(second.outcome()).isEqualTo(first.outcome());
        assertThat(second.actions()).isEqualTo(first.actions());
    }

    @Test
    void anotherSeedChangesTheLog() {
        Loadout loadout = loadout("ember-slash", "cinder-brand", "gale-cut", "bone-break",
                "bloodthirst", "swift-step");

        BattleResult first = fight(1, "gale-wisp", loadout);
        BattleResult second = fight(2, "gale-wisp", loadout);

        assertThat(second.events()).isNotEqualTo(first.events());
    }

    @Test
    void endlessFightEndsByTimeout() {
        EnemyTemplate immortal = new EnemyTemplate("wall", "Стена", "Не пробить",
                Element.WATER, 100_000, 1, 400, 10, 10,
                List.of("gale-cut"));
        Combatant hero = Combatant.hero(CONTENT.hero(), loadout("ember-slash", "gale-cut",
                "bone-break", "frost-lance", "bloodthirst", "thick-hide"));
        Combatant enemy = Combatant.enemy(immortal, CONTENT.techniquesOf(immortal));

        BattleResult result = engine.resolve(CombatState.start(5, hero, enemy, 20));

        assertThat(result.outcome()).isEqualTo(Outcome.DEFEAT_TIMEOUT);
        assertThat(result.actions()).isEqualTo(20);
    }

    @Test
    void whenEverythingIsOnCooldownHeroUsesBasicAttack() {
        Technique rare = new Technique("rare", "Редкий удар", "Кулдаун 9",
                Element.FIRE, 9, 90, 1, 0, null);
        List<Technique> fourRare = List.of(rare,
                new Technique("rare2", "Редкий удар 2", "", Element.FIRE, 9, 90, 1, 0, null),
                new Technique("rare3", "Редкий удар 3", "", Element.FIRE, 9, 90, 1, 0, null),
                new Technique("rare4", "Редкий удар 4", "", Element.FIRE, 9, 90, 1, 0, null));
        List<Charm> charms = CONTENT.charms().subList(0, 2);
        Combatant hero = Combatant.hero(CONTENT.hero(), new Loadout(fourRare, charms));

        EnemyTemplate slow = new EnemyTemplate("slow", "Увалень", "", Element.WIND,
                2000, 5, 1, 20, 50, List.of("gale-cut"));
        BattleResult result = engine.resolve(
                CombatState.start(11, hero, Combatant.enemy(slow, CONTENT.techniquesOf(slow)), 40));

        long fallbacks = result.events().stream()
                .filter(e -> e instanceof TechniqueUsed used && used.fallback())
                .count();
        assertThat(fallbacks).isGreaterThan(0);
    }

    @Test
    void fasterUnitActsMoreOften() {
        Combatant fast = Combatant.hero(CONTENT.hero(),
                loadout("gale-cut", "ember-slash", "frost-lance", "bone-break",
                        "swift-step", "thick-hide"));
        EnemyTemplate slowTemplate = new EnemyTemplate("slow", "Увалень", "", Element.WIND,
                400, 1, 1, 40, 10, List.of("gale-cut"));
        Combatant slow = Combatant.enemy(slowTemplate, CONTENT.techniquesOf(slowTemplate));

        BattleResult result = engine.resolve(CombatState.start(3, fast, slow, 40));

        long heroTurns = result.events().stream()
                .filter(e -> e instanceof TurnBegan began && began.actorId().equals(fast.id()))
                .count();
        long enemyTurns = result.events().stream()
                .filter(e -> e instanceof TurnBegan began && began.actorId().equals(slow.id()))
                .count();

        assertThat(heroTurns).isGreaterThan(enemyTurns * 2);
    }

    @Test
    void turnBeganReportsGaugesForUi() {
        Loadout loadout = loadout("ember-slash", "gale-cut", "bone-break", "frost-lance",
                "bloodthirst", "thick-hide");
        EnemyTemplate template = CONTENT.enemy("ash-crawler").orElseThrow();
        Combatant hero = Combatant.hero(CONTENT.hero(), loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));

        var state = CombatState.start(9, hero, enemy);
        var step = engine.step(state);

        TurnBegan began = step.events().stream()
                .filter(TurnBegan.class::isInstance)
                .map(TurnBegan.class::cast)
                .findFirst()
                .orElseThrow();

        // Шкалы обоих юнитов видны UI, а действующий накопил полную шкалу.
        assertThat(began.gauges()).containsKeys(hero.id(), enemy.id());
        assertThat(began.gauges().get(began.actorId())).isEqualTo(CombatEngine.ACTION_GAUGE);
    }

    @Test
    void loadoutRequiresExactlyFourTechniquesAndTwoCharms() {
        List<Technique> techniques = CONTENT.techniques();
        List<Charm> charms = CONTENT.charms();

        assertThatThrownBy(() -> new Loadout(techniques.subList(0, 3), charms.subList(0, 2)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4");
        assertThatThrownBy(() -> new Loadout(techniques.subList(0, 4), charms.subList(0, 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2");
    }

    private BattleResult fight(long seed, String enemyId, Loadout loadout) {
        EnemyTemplate template = CONTENT.enemy(enemyId).orElseThrow();
        Combatant hero = Combatant.hero(CONTENT.hero(), loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));
        BattleResult result = engine.resolve(CombatState.start(seed, hero, enemy, 200));
        BattleAnalysis.of(result.events(), HERO_ID);
        return result;
    }

    private Loadout loadout(String... ids) {
        List<Technique> techniques = List.of(
                technique(ids[0]), technique(ids[1]), technique(ids[2]), technique(ids[3]));
        List<Charm> charms = List.of(charm(ids[4]), charm(ids[5]));
        return new Loadout(techniques, charms);
    }

    private Technique technique(String id) {
        return CONTENT.technique(id).orElseThrow();
    }

    private Charm charm(String id) {
        return CONTENT.charm(id).orElseThrow();
    }
}
