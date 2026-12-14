package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;
import com.game.nightdelve.core.combat.CombatEvent.TurnBegan;
import com.game.nightdelve.core.combat.CombatEngine.BattleResult;
import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.ContentLoader;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.HeroProfile;
import com.game.nightdelve.core.content.Technique;
import com.game.nightdelve.core.element.Element;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CombatEngineTest {

    private static final ContentLibrary CONTENT = new ContentLoader().load();
    /**
     * Боевые тесты не зависят от баланса путей: здесь фиксированный профиль,
     * чтобы правка чисел контента не ломала проверки движка.
     */
    private static final HeroProfile TEST_HERO = new HeroProfile("delver", "Спускающийся", "",
            Element.FIRE, 260, 38, 14, 100, 80, 8, 0, 5, 5, 0);
    private static final String HERO_ID = TEST_HERO.id();
    private final CombatEngine engine = new CombatEngine();

    @Test
    void strongLoadoutWinsMostFights() {
        Loadout loadout = loadout("ember-slash", "gale-cut", "bone-break", "frost-lance",
                "bloodthirst", "thick-hide", "keen-eye", "swift-step");

        int wins = 0;
        for (long seed = 1; seed <= 50; seed++) {
            if (fight(seed, "ash-crawler", loadout).outcome().isVictory()) {
                wins++;
            }
        }

        assertThat(wins).isBetween(40, 50);
    }

    @Test
    void sameSeedAndLoadoutGiveSameLog() {
        Loadout loadout = loadout("cinder-brand", "frost-lance", "gale-flurry", "living-water",
                "swift-step", "last-stand", "steady-grip", "iron-guard");

        BattleResult first = fight(777, "frost-warden", loadout);
        BattleResult second = fight(777, "frost-warden", loadout);

        assertThat(second.events()).isEqualTo(first.events());
        assertThat(second.outcome()).isEqualTo(first.outcome());
        assertThat(second.actions()).isEqualTo(first.actions());
    }

    @Test
    void anotherSeedChangesTheLog() {
        Loadout loadout = loadout("ember-slash", "cinder-brand", "gale-cut", "bone-break",
                "bloodthirst", "swift-step", "keen-eye", "heavy-hand");

        BattleResult first = fight(1, "gale-wisp", loadout);
        BattleResult second = fight(2, "gale-wisp", loadout);

        assertThat(second.events()).isNotEqualTo(first.events());
    }

    @Test
    void endlessFightEndsByTimeout() {
        EnemyTemplate immortal = new EnemyTemplate("wall", "Стена", "не пробить",
                Element.WATER, 100_000, 1, 400, 10, 10,
                List.of("gale-cut"));
        Combatant hero = Combatant.hero(TEST_HERO, loadout("ember-slash", "gale-cut",
                "bone-break", "frost-lance", "bloodthirst", "thick-hide", "keen-eye", "swift-step"));
        Combatant enemy = Combatant.enemy(immortal, CONTENT.techniquesOf(immortal));

        BattleResult result = engine.resolve(CombatState.start(5, hero, enemy, 20));

        assertThat(result.outcome()).isEqualTo(Outcome.DEFEAT_TIMEOUT);
        assertThat(result.actions()).isEqualTo(20);
    }

    @Test
    void whenEverythingIsOnCooldownHeroUsesBasicAttack() {
        Technique rare = new Technique("rare", "Редкий удар", "кулдаун 9",
                Element.FIRE, 9, 90, 1, 0, null);
        List<Technique> fourRare = List.of(rare,
                new Technique("rare2", "Редкий удар 2", "", Element.FIRE, 9, 90, 1, 0, null),
                new Technique("rare3", "Редкий удар 3", "", Element.FIRE, 9, 90, 1, 0, null),
                new Technique("rare4", "Редкий удар 4", "", Element.FIRE, 9, 90, 1, 0, null));
        Combatant hero = Combatant.hero(TEST_HERO, Loadout.bare(fourRare));

        EnemyTemplate slow = new EnemyTemplate("slow", "Стоячий", "", Element.WIND,
                2000, 5, 1, 20, 50, List.of("gale-cut"));
        BattleResult result = engine.resolve(
                CombatState.start(11, hero, Combatant.enemy(slow, CONTENT.techniquesOf(slow)), 40));

        long fallbacks = result.events().stream()
                .filter(e -> e instanceof TechniqueUsed used && used.fallback())
                .count();
        assertThat(fallbacks).isGreaterThan(0);
    }

    @Test
    void fasterUnitActsMoreOftenButNotProportionally() {
        Combatant fast = Combatant.hero(TEST_HERO,
                loadout("gale-cut", "ember-slash", "frost-lance", "bone-break",
                        "swift-step", "thick-hide", "keen-eye", "steady-grip"));
        EnemyTemplate slowTemplate = new EnemyTemplate("slow", "Стоячий", "", Element.WIND,
                4000, 1, 1, 40, 10, List.of("gale-cut"));
        Combatant slow = Combatant.enemy(slowTemplate, CONTENT.techniquesOf(slowTemplate));

        BattleResult result = engine.resolve(CombatState.start(3, fast, slow, 40));

        long heroTurns = result.events().stream()
                .filter(e -> e instanceof TurnBegan began && began.actorId().equals(fast.id()))
                .count();
        long enemyTurns = result.events().stream()
                .filter(e -> e instanceof TurnBegan began && began.actorId().equals(slow.id()))
                .count();

        // Скорость выше в ~3 раза, ходов — примерно в 1.7 раза: корень, а не прямая.
        assertThat(heroTurns).isGreaterThan(enemyTurns);
        assertThat(heroTurns).isLessThan(enemyTurns * 3);
    }

    @Test
    void techniqueOrderDecidesWhichSkillIsUsedFirst() {
        Loadout loadout = loadout("bone-break", "gale-cut", "ember-slash", "frost-lance",
                "bloodthirst", "thick-hide", "keen-eye", "swift-step");
        EnemyTemplate template = CONTENT.enemy("ash-crawler").orElseThrow();
        Combatant hero = Combatant.hero(TEST_HERO, loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));

        BattleResult result = engine.resolve(CombatState.start(4, hero, enemy, 3));

        String firstTechnique = result.events().stream()
                .filter(TechniqueUsed.class::isInstance)
                .map(TechniqueUsed.class::cast)
                .filter(used -> used.actorId().equals(hero.id()))
                .findFirst()
                .orElseThrow()
                .techniqueId();

        assertThat(firstTechnique).isEqualTo("bone-break");
    }

    @Test
    void everySlotGetsUsedEvenWithShortCooldownFirst() {
        Loadout loadout = loadout("gale-cut", "ember-slash", "frost-lance", "bone-break",
                "bloodthirst", "thick-hide", "keen-eye", "swift-step");
        EnemyTemplate template = new EnemyTemplate("dummy", "Болван", "", Element.WIND,
                5000, 1, 1, 10, 10, List.of("gale-cut"));
        Combatant hero = Combatant.hero(TEST_HERO, loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));

        BattleResult result = engine.resolve(CombatState.start(4, hero, enemy, 60));

        List<String> used = result.events().stream()
                .filter(TechniqueUsed.class::isInstance)
                .map(TechniqueUsed.class::cast)
                .filter(event -> event.actorId().equals(hero.id()))
                .map(TechniqueUsed::techniqueId)
                .toList();

        // Короткий кулдаун первого слота не должен съедать ходы последнего.
        assertThat(used).contains("gale-cut", "ember-slash", "frost-lance", "bone-break");
    }

    @Test
    void turnBeganReportsGaugesForUi() {
        Loadout loadout = loadout("ember-slash", "gale-cut", "bone-break", "frost-lance",
                "bloodthirst", "thick-hide", "keen-eye", "swift-step");
        EnemyTemplate template = CONTENT.enemy("ash-crawler").orElseThrow();
        Combatant hero = Combatant.hero(TEST_HERO, loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));

        var state = CombatState.start(9, hero, enemy);
        var step = engine.step(state);

        TurnBegan began = step.events().stream()
                .filter(TurnBegan.class::isInstance)
                .map(TurnBegan.class::cast)
                .findFirst()
                .orElseThrow();

        // Шкалы обоих юнитов нужны UI, а действующий добирает полную шкалу.
        assertThat(began.gauges()).containsKeys(hero.id(), enemy.id());
        assertThat(began.gauges().get(began.actorId())).isEqualTo(CombatEngine.ACTION_GAUGE);
    }

    @Test
    void loadoutRequiresFourTechniquesAndAtMostFourCharms() {
        List<Technique> techniques = CONTENT.techniques();
        List<Charm> charms = CONTENT.charms();

        assertThatThrownBy(() -> new Loadout(techniques.subList(0, 3), charms.subList(0, 2)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4");
        assertThatThrownBy(() -> new Loadout(techniques.subList(0, 4), charms.subList(0, 5)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4");
        assertThat(new Loadout(techniques.subList(0, 4), charms.subList(0, 3)).charms())
                .hasSize(3);
    }

    private BattleResult fight(long seed, String enemyId, Loadout loadout) {
        EnemyTemplate template = CONTENT.enemy(enemyId).orElseThrow();
        Combatant hero = Combatant.hero(TEST_HERO, loadout);
        Combatant enemy = Combatant.enemy(template, CONTENT.techniquesOf(template));
        BattleResult result = engine.resolve(CombatState.start(seed, hero, enemy, 200));
        BattleAnalysis.of(result.events(), HERO_ID);
        return result;
    }

    private Loadout loadout(String... ids) {
        List<Technique> techniques = List.of(
                technique(ids[0]), technique(ids[1]), technique(ids[2]), technique(ids[3]));
        List<Charm> charms = List.of(
                charm(ids[4]), charm(ids[5]), charm(ids[6]), charm(ids[7]));
        return new Loadout(techniques, charms);
    }

    private Technique technique(String id) {
        return CONTENT.technique(id).orElseThrow();
    }

    private Charm charm(String id) {
        return CONTENT.charm(id).orElseThrow();
    }
}
