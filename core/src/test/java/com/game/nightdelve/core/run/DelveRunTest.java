package com.game.nightdelve.core.run;

import com.game.nightdelve.core.combat.Loadout;
import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.ContentLoader;
import com.game.nightdelve.core.content.HeroPath;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверки спуска: детерминизм, перенос ран между этажами, награды и конец
 * забега. Тесты идут через тот же публичный вход, что и игра.
 */
class DelveRunTest {

    private static final ContentLibrary CONTENT = new ContentLoader().load();
    private static final DelveRun RUN = new DelveRun(CONTENT.plan(), CONTENT);

    @Test
    void sameSeedGivesSameRun() {
        Loadout loadout = startingLoadout();

        RunState first = play(11, loadout, 6);
        RunState second = play(11, loadout, 6);

        assertThat(second).isEqualTo(first);
    }

    @Test
    void hundredSeedsGiveSameRun() {
        // SC-001: один seed — один спуск, проверка не на одном примере.
        Loadout loadout = startingLoadout();
        for (long seed = 0; seed < 100; seed++) {
            assertThat(play(seed, loadout, 4))
                    .as("seed %d должен повторяться", seed)
                    .isEqualTo(play(seed, loadout, 4));
        }
    }

    @Test
    void hundredSeedsGiveSameRunForEveryPath() {
        // SC-003: путь входит в состояние, поэтому у каждого пути свой повтор.
        for (HeroPath path : CONTENT.paths()) {
            Loadout loadout = new Loadout(CONTENT.startingTechniques(path), List.of());
            for (long seed = 0; seed < 100; seed++) {
                assertThat(play(seed, path, loadout, 4))
                        .as("путь %s, seed %d должен повторяться", path.id(), seed)
                        .isEqualTo(play(seed, path, loadout, 4));
            }
        }
    }

    @Test
    void everyPathStartsFromItsOwnNumbersAndKit() {
        for (HeroPath path : CONTENT.paths()) {
            Loadout kit = new Loadout(CONTENT.startingTechniques(path), List.of());

            RunState state = RUN.start(1, path, kit);

            assertThat(state.path()).isEqualTo(path);
            assertThat(state.hp())
                    .as("старт пути %s", path.id())
                    .isEqualTo(RUN.maxHp(path, kit));
            assertThat(state.loadout().techniques().stream().map(t -> t.id()).toList())
                    .as("набор пути %s", path.id())
                    .containsExactlyElementsOf(path.startingTechniques());
        }
    }

    @Test
    void pathsDifferInNumbersElementsAndKits() {
        assertThat(CONTENT.paths().stream().map(p -> p.element().name()).distinct().count())
                .as("стихии путей")
                .isGreaterThanOrEqualTo(3);
        assertThat(CONTENT.paths().stream().map(HeroPath::maxHp).distinct().count())
                .as("HP путей")
                .isGreaterThan(1);
        assertThat(CONTENT.paths().stream().map(HeroPath::startingTechniques).distinct().count())
                .as("наборы путей не совпадают")
                .isEqualTo(CONTENT.paths().size());
    }

    @Test
    void carriedHpAlwaysEqualsBattleRemainder() {
        // SC-004: HP на входе в следующий этаж — ровно остаток прошлого боя.
        Loadout loadout = startingLoadout();
        int checked = 0;
        for (long seed = 0; seed < 250 && checked < 1000; seed++) {
            RunState state = RUN.start(seed, loadout);
            int guard = 0;
            while (state.active() && guard++ < 30) {
                if (state.phase() == RunPhase.REWARD) {
                    state = RUN.claim(state, RUN.offer(state), 0, 0);
                    continue;
                }
                int beforeHp = state.hp();
                DelveRun.Fight fight = RUN.fight(state);
                int left = fight.result().finalState().hero().orElseThrow().hp();
                assertThat(fight.state().hp())
                        .as("seed %d, этаж %d", seed, state.floor())
                        .isEqualTo(left);
                // Лечение внутри боя может поднять HP выше входа, но не выше запаса.
                assertThat(fight.state().hp()).isNotNegative()
                        .isLessThanOrEqualTo(RUN.maxHp(fight.state()));
                assertThat(beforeHp).isNotNegative();
                state = fight.state();
                checked++;
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(1000);
    }

    @Test
    void differentSeedsPickDifferentOpponents() {
        Loadout loadout = startingLoadout();
        boolean differs = false;
        String first = opponentName(RUN.start(1, loadout), 2);
        for (long seed = 2; seed < 12 && !differs; seed++) {
            differs = !first.equals(opponentName(RUN.start(seed, loadout), 2));
        }
        assertThat(differs).isTrue();
    }

    @Test
    void woundsCarryBetweenFloors() {
        Loadout loadout = startingLoadout();
        RunState state = RUN.start(5, loadout);
        int startHp = state.hp();
        assertThat(startHp).isEqualTo(RUN.maxHp(state));

        DelveRun.Fight fight = RUN.fight(state);
        int leftAfterFight = fight.result().finalState().hero().orElseThrow().hp();

        assertThat(fight.state().hp()).isEqualTo(leftAfterFight);
        assertThat(fight.state().hp()).isLessThanOrEqualTo(startHp);
    }

    @Test
    void guardianStandsOnLastFloorOfTier() {
        RunPlan plan = CONTENT.plan();
        int guardianFloor = plan.tiers().get(0).floorCount();

        assertThat(plan.isGuardianFloor(guardianFloor)).isTrue();
        assertThat(plan.isGuardianFloor(guardianFloor - 1)).isFalse();

        RunState state = RUN.start(3, startingLoadout());
        RunState onGuardian = new RunState(state.seed(), state.path(), guardianFloor, state.hp(),
                state.loadout(), RunPhase.DELVING, List.of());
        assertThat(RUN.opponentOf(onGuardian).id())
                .isEqualTo(plan.tiers().get(0).guardianId());
    }

    @Test
    void offerAlwaysHasTechniqueAndAnotherCard() {
        RunState afterFight = fightOnce(7);

        assertThat(afterFight.phase()).isEqualTo(RunPhase.REWARD);
        RewardOffer offer = RUN.offer(afterFight);
        assertThat(offer.cards()).hasSize(RewardOffer.CARDS);
        assertThat(offer.cards()).anyMatch(c -> c.kind() == RewardCard.RewardKind.TECHNIQUE);
        assertThat(offer.cards()).anyMatch(c -> c.kind() != RewardCard.RewardKind.TECHNIQUE);
        assertThat(RUN.offer(afterFight)).isEqualTo(offer);
    }

    @Test
    void choosingTechniquePutsItIntoSlotAndAdvancesFloor() {
        RunState afterFight = fightOnce(7);
        RewardOffer offer = RUN.offer(afterFight);
        int index = indexOf(offer, RewardCard.RewardKind.TECHNIQUE);
        RewardCard card = offer.cards().get(index);

        RunState next = RUN.claim(afterFight, offer, index, 2);

        assertThat(next.phase()).isEqualTo(RunPhase.DELVING);
        assertThat(next.floor()).isEqualTo(afterFight.floor() + 1);
        assertThat(next.loadout().techniques().get(2).id()).isEqualTo(card.id());
        assertThat(next.taken()).contains(card);
    }

    @Test
    void healNeverGoesAboveMaximum() {
        RunState afterFight = fightOnce(7);
        RewardOffer offer = RUN.offer(afterFight);
        int index = indexOf(offer, RewardCard.RewardKind.HEAL);
        if (index < 0) {
            return;
        }
        RunState next = RUN.claim(afterFight, offer, index, 0);

        assertThat(next.hp()).isLessThanOrEqualTo(RUN.maxHp(next));
    }

    @Test
    void deathEndsTheRunAndSummaryCountsClearedFloors() {
        // Один HP против последнего стража: спуск кончается на этом же этаже.
        Loadout loadout = startingLoadout();
        RunState state = new RunState(2, CONTENT.defaultPath(), CONTENT.plan().totalFloors(), 1,
                loadout, RunPhase.DELVING, List.of());

        RunState after = RUN.fight(state).state();

        assertThat(after.active()).isFalse();
        if (after.phase() == RunPhase.DEFEATED) {
            DelveRun.RunSummary summary = RUN.summary(after);
            assertThat(summary.phase()).isEqualTo(RunPhase.DEFEATED);
            assertThat(summary.floorsCleared())
                    .isEqualTo(CONTENT.plan().totalFloors() - 1);
            assertThat(after.hp()).isZero();
        }
    }

    @Test
    void charmOfferNeverRepeatsAnEquippedCharm() {
        Loadout full = new Loadout(
                List.of(CONTENT.technique("ember-slash").orElseThrow(),
                        CONTENT.technique("gale-cut").orElseThrow(),
                        CONTENT.technique("frost-lance").orElseThrow(),
                        CONTENT.technique("bone-break").orElseThrow()),
                CONTENT.charms().subList(0, Loadout.CHARM_SLOTS));
        RunState before = RUN.start(13, full);
        RunState afterFight = RUN.fight(before).state();

        RewardOffer offer = RUN.offer(afterFight);
        RewardCard charmCard = null;
        int index = -1;
        for (int i = 0; i < offer.cards().size(); i++) {
            RewardCard card = offer.cards().get(i);
            if (card.kind() == RewardCard.RewardKind.CHARM) {
                assertThat(full.hasCharm(card.id()))
                        .as("надетый амулет %s не должен быть наградой", card.id())
                        .isFalse();
                charmCard = card;
                index = i;
            }
        }
        if (charmCard != null) {
            // Полная сборка: замена слота не должна ронять забег дубликатом.
            RunState next = RUN.claim(afterFight, offer, index, 0);
            assertThat(next.loadout().charms()).hasSize(Loadout.CHARM_SLOTS);
            assertThat(next.loadout().charms().stream().map(Charm::id).distinct().count())
                    .isEqualTo(Loadout.CHARM_SLOTS);
        }
    }

    @Test
    void strongBuildCanFinishTheWholeRun() {
        // SC-002: спуск проходится до конца, а не только «не падает».
        Loadout strong = new Loadout(
                List.of(CONTENT.technique("ember-slash").orElseThrow(),
                        CONTENT.technique("cinder-brand").orElseThrow(),
                        CONTENT.technique("frost-lance").orElseThrow(),
                        CONTENT.technique("frost-ward").orElseThrow()),
                CONTENT.charms().subList(0, Loadout.CHARM_SLOTS));

        boolean won = false;
        for (long seed = 1; seed <= 20; seed++) {
            RunState state = playBalanced(seed, strong);
            assertThat(state.hp()).as("seed %d", seed).isNotNegative();
            if (state.phase() == RunPhase.VICTORIOUS) {
                won = true;
                DelveRun.RunSummary summary = RUN.summary(state);
                assertThat(summary.floorsCleared())
                        .isEqualTo(CONTENT.plan().totalFloors());
                assertThat(summary.taken())
                        .hasSize(CONTENT.plan().totalFloors() - 1);
            }
        }
        assertThat(won).as("сильная сборка должна проходить спуск").isTrue();
    }

    /**
     * Забег с человеческой политикой: лечиться, когда больно, иначе брать
     * технику в самый слабый слот. Так тест играет так же, как игрок, а не
     * «берёт первую карту».
     */
    private RunState playBalanced(long seed, Loadout loadout) {
        RunState state = RUN.start(seed, loadout);
        int guard = 0;
        while (state.active() && guard++ < 100) {
            if (state.phase() == RunPhase.REWARD) {
                RewardOffer offer = RUN.offer(state);
                int index = balancedCard(offer, state);
                state = RUN.claim(state, offer, index, weakestSlot(state.loadout()));
            } else {
                state = RUN.fight(state).state();
            }
        }
        return state;
    }

    private int balancedCard(RewardOffer offer, RunState state) {
        int maxHp = RUN.maxHp(state);
        boolean hurt = state.hp() * 100 < maxHp * 55;
        int heal = indexOf(offer, RewardCard.RewardKind.HEAL);
        int technique = indexOf(offer, RewardCard.RewardKind.TECHNIQUE);
        if (hurt && heal >= 0) {
            return heal;
        }
        if (technique >= 0) {
            return technique;
        }
        return 0;
    }

    /** Слот с самой слабой техникой: награда не должна падать в лучший слот. */
    private int weakestSlot(Loadout loadout) {
        int best = 0;
        int bestValue = Integer.MAX_VALUE;
        for (int i = 0; i < loadout.techniques().size(); i++) {
            var technique = loadout.techniques().get(i);
            int value = technique.damagePercent() + technique.healPercent() * 2;
            if (value < bestValue) {
                bestValue = value;
                best = i;
            }
        }
        return best;
    }

    /** Играет забег на несколько этажей, выбирая первую карту награды. */
    private RunState play(long seed, Loadout loadout, int floors) {
        return play(seed, CONTENT.defaultPath(), loadout, floors);
    }

    private RunState play(long seed, HeroPath path, Loadout loadout, int floors) {
        RunState state = RUN.start(seed, path, loadout);
        int guard = 0;
        while (state.active() && guard++ < floors * 3) {
            if (state.phase() == RunPhase.REWARD) {
                RewardOffer offer = RUN.offer(state);
                state = RUN.claim(state, offer, 0, 0);
            } else {
                state = RUN.fight(state).state();
            }
        }
        return state;
    }

    private RunState fightOnce(long seed) {
        RunState state = RUN.start(seed, startingLoadout());
        DelveRun.Fight fight = RUN.fight(state);
        return fight.state();
    }

    private String opponentName(RunState state, int floor) {
        RunState atFloor = new RunState(state.seed(), state.path(), floor, state.hp(),
                state.loadout(), RunPhase.DELVING, List.of());
        return RUN.opponentOf(atFloor).name();
    }

    private int indexOf(RewardOffer offer, RewardCard.RewardKind kind) {
        for (int i = 0; i < offer.cards().size(); i++) {
            if (offer.cards().get(i).kind() == kind) {
                return i;
            }
        }
        return -1;
    }

    private Loadout startingLoadout() {
        return new Loadout(
                List.of(CONTENT.technique("ember-slash").orElseThrow(),
                        CONTENT.technique("gale-cut").orElseThrow(),
                        CONTENT.technique("frost-lance").orElseThrow(),
                        CONTENT.technique("bone-break").orElseThrow()),
                List.of());
    }
}
