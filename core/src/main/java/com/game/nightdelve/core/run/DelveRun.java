package com.game.nightdelve.core.run;

import com.game.nightdelve.core.combat.CombatEngine;
import com.game.nightdelve.core.combat.CombatState;
import com.game.nightdelve.core.combat.Combatant;
import com.game.nightdelve.core.combat.Loadout;
import com.game.nightdelve.core.combat.Outcome;
import com.game.nightdelve.core.combat.Rng;
import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.HeroPath;
import com.game.nightdelve.core.content.Technique;
import com.game.nightdelve.core.run.RewardCard.RewardKind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Спуск: этажи, бои, награды и итог. Вся логика забега живёт здесь, UI только
 * показывает то, что вернул движок.
 *
 * <p>Детерминизм держится на одном правиле: любой выбор (враг этажа, карты
 * награды, seed боя) выводится из seed забега и номера этажа. Ни времени, ни
 * глобального состояния — повтор с тем же seed даёт тот же спуск.
 */
public final class DelveRun {

    /** Предел действий одного боя: дольше спуск не тянется. */
    public static final int ACTION_LIMIT = 80;

    /** Порог, ниже которого лечение в награде предлагается охотнее. */
    private static final int HURT_PERCENT = 60;

    private final RunPlan plan;
    private final ContentLibrary content;
    private final CombatEngine engine;

    public DelveRun(RunPlan plan, ContentLibrary content) {
        this.plan = plan;
        this.content = content;
        this.engine = new CombatEngine();
    }

    public RunPlan plan() {
        return plan;
    }

    public ContentLibrary content() {
        return content;
    }

    /** Новый спуск с путём по умолчанию: первый этаж, полный запас HP. */
    public RunState start(long seed, Loadout loadout) {
        return start(seed, content.defaultPath(), loadout);
    }

    /** Новый спуск выбранным путём: первый этаж, полный запас HP. */
    public RunState start(long seed, HeroPath path, Loadout loadout) {
        return new RunState(seed, path, 1, maxHp(path, loadout), loadout, RunPhase.DELVING, List.of());
    }

    /** Максимум HP сборки с выбранным путём: тот же расчёт, что у бойца в бою. */
    public int maxHp(HeroPath path, Loadout loadout) {
        return Combatant.hero(path.profile(), loadout).maxHp();
    }

    /** Максимум HP текущего спуска: путь уже в состоянии, отдельно его не носят. */
    public int maxHp(RunState state) {
        return maxHp(state.path(), state.loadout());
    }

    /** Противник текущего этажа. */
    public EnemyTemplate opponentOf(RunState state) {
        if (!plan.tierOf(state.floor()).id().isBlank()) {
            RunTier tier = plan.tierOf(state.floor());
            if (plan.isGuardianFloor(state.floor())) {
                return enemy(tier.guardianId());
            }
            List<String> pool = tier.enemyIds();
            Rng rng = rngFor(state, 11);
            Rng.Next pick = rng.nextInt(pool.size());
            return enemy(pool.get(pick.asInt()));
        }
        throw new IllegalStateException("этаж " + state.floor() + " без яруса");
    }

    /**
     * Проводит бой этажа. Остаток HP героя пишется в новое состояние: раны
     * тянутся дальше, и лечиться приходится наградой, а не «новым боем».
     */
    public Fight fight(RunState state) {
        if (state.phase() != RunPhase.DELVING) {
            throw new IllegalStateException("бой запрошен в фазе " + state.phase());
        }
        EnemyTemplate template = opponentOf(state);
        Combatant hero = Combatant.hero(state.path().profile(), state.loadout(), state.hp());
        Combatant enemy = Combatant.enemy(template, content.techniquesOf(template));

        Rng battle = rngFor(state, 23);
        CombatEngine.BattleResult result = engine.resolve(
                CombatState.start(battle.state(), hero, enemy, ACTION_LIMIT));

        int heroHp = result.finalState().hero().map(Combatant::hp).orElse(0);
        RunState next;
        if (result.outcome() == Outcome.VICTORY) {
            next = state.floor() >= plan.totalFloors()
                    ? state.finish(RunPhase.VICTORIOUS, heroHp)
                    : new RunState(state.seed(), state.path(), state.floor(), heroHp,
                    state.loadout(), RunPhase.REWARD, state.taken());
        } else {
            next = state.finish(RunPhase.DEFEATED, heroHp);
        }
        return new Fight(next, result);
    }

    /** Три карты награды за пройденный этаж. */
    public RewardOffer offer(RunState state) {
        if (state.phase() != RunPhase.REWARD) {
            throw new IllegalStateException("награда запрошена в фазе " + state.phase());
        }
        int maxHp = maxHp(state);
        List<RewardCard> techniques = techniqueCards(state.loadout());
        List<RewardCard> charms = charmCards(state.loadout());
        if (techniques.isEmpty()) {
            throw new IllegalStateException("в контенте нет техник для награды");
        }
        if (charms.isEmpty()) {
            throw new IllegalStateException("в контенте нет пассивок для награды");
        }

        Rng rng = rngFor(state, 31);
        List<RewardCard> cards = new ArrayList<>();
        Set<String> keys = new HashSet<>();

        Rng.Next first = rng.nextInt(techniques.size());
        rng = new Rng(first.state());
        RewardCard technique = techniques.get(first.asInt());
        cards.add(technique);
        keys.add(technique.kind() + ":" + technique.id());

        Rng.Next second = rng.nextInt(charms.size());
        rng = new Rng(second.state());
        RewardCard charm = charms.get(second.asInt());
        cards.add(charm);
        keys.add(charm.kind() + ":" + charm.id());

        Rng.Next third = rng.nextInt(100);
        boolean hurt = state.hp() * 100 < maxHp * HURT_PERCENT;
        RewardCard last;
        if (hurt || third.asInt() % 2 == 0) {
            last = healCard(maxHp);
        } else {
            last = extra(techniques, charms, keys);
        }
        cards.add(last);

        return new RewardOffer(state.floor(), cards);
    }

    /**
     * Применяет выбранную карту. Для техники {@code slot} — номер слота,
     * который она занимает; для пассивки — номер заменяемой, если места нет.
     */
    public RunState claim(RunState state, RewardOffer offer, int cardIndex, int slot) {
        if (state.phase() != RunPhase.REWARD) {
            throw new IllegalStateException("награда уже выбрана: фаза " + state.phase());
        }
        if (offer.floor() != state.floor()) {
            throw new IllegalArgumentException("награда за этаж " + offer.floor()
                    + ", а спуск на этаже " + state.floor());
        }
        if (cardIndex < 0 || cardIndex >= offer.cards().size()) {
            throw new IllegalArgumentException("нет карты " + cardIndex);
        }

        RewardCard card = offer.cards().get(cardIndex);
        Loadout loadout = switch (card.kind()) {
            case TECHNIQUE -> state.loadout().withTechnique(slot, technique(card.id()));
            case CHARM -> state.loadout().withCharm(charm(card.id()), slot);
            case HEAL -> state.loadout();
        };

        int maxHp = maxHp(state.path(), loadout);
        int hp = card.kind() == RewardKind.HEAL
                ? Math.min(maxHp, state.hp() + maxHp * card.magnitude() / 100)
                : Math.min(state.hp(), maxHp);

        RunState withReward = new RunState(state.seed(), state.path(), state.floor(), hp, loadout,
                state.phase(), state.taken()).withTaken(card, RunPhase.DELVING);
        return withReward.advance(state.floor() + 1, hp);
    }

    /** Итог спуска одним значением для экрана результата. */
    public RunSummary summary(RunState state) {
        int cleared = switch (state.phase()) {
            case VICTORIOUS -> plan.totalFloors();
            case DEFEATED -> state.floor() - 1;
            default -> state.floor() - 1;
        };
        return new RunSummary(state.seed(), state.path(), cleared, plan.totalFloors(), state.phase(),
                state.hp(), maxHp(state), state.loadout(), state.taken());
    }

    private RewardCard extra(List<RewardCard> techniques, List<RewardCard> charms, Set<String> used) {
        for (RewardCard card : techniques) {
            if (!used.contains(card.kind() + ":" + card.id())) {
                return card;
            }
        }
        for (RewardCard card : charms) {
            if (!used.contains(card.kind() + ":" + card.id())) {
                return card;
            }
        }
        return healCard(100);
    }

    private RewardCard healCard(int maxHp) {
        int magnitude = plan.healPercent();
        return new RewardCard(RewardKind.HEAL, "heal",
                "Отдых на уступе",
                "Восстановить " + magnitude + "% запаса HP (" + (maxHp * magnitude / 100) + ").",
                magnitude);
    }

    private List<RewardCard> techniqueCards(Loadout loadout) {
        List<RewardCard> cards = new ArrayList<>();
        for (Technique technique : content.techniques()) {
            if (!loadout.hasTechnique(technique.id())) {
                cards.add(new RewardCard(RewardKind.TECHNIQUE, technique.id(), technique.name(),
                        technique.description(), technique.damagePercent()));
            }
        }
        if (cards.isEmpty()) {
            for (Technique technique : content.techniques()) {
                cards.add(new RewardCard(RewardKind.TECHNIQUE, technique.id(), technique.name(),
                        technique.description(), technique.damagePercent()));
            }
        }
        return cards;
    }

    private List<RewardCard> charmCards(Loadout loadout) {
        List<RewardCard> cards = new ArrayList<>();
        for (Charm charm : content.charms()) {
            // Надетую пассивку не предлагаем снова: иначе замена слота может
            // поставить вторую копию и сборка станет невалидной.
            if (loadout.hasCharm(charm.id())) {
                continue;
            }
            cards.add(new RewardCard(RewardKind.CHARM, charm.id(), charm.name(),
                    charm.description(), charm.magnitude()));
        }
        return cards;
    }

    private Technique technique(String id) {
        return content.technique(id)
                .orElseThrow(() -> new IllegalStateException("нет техники " + id));
    }

    private Charm charm(String id) {
        return content.charm(id)
                .orElseThrow(() -> new IllegalStateException("нет амулета " + id));
    }

    private EnemyTemplate enemy(String id) {
        return content.enemy(id)
                .orElseThrow(() -> new IllegalStateException("нет врага " + id));
    }

    /** Seed, выведенный из забега, этажа и соли: одно место вместо трёх формул. */
    private static Rng rngFor(RunState state, int salt) {
        long mixed = state.seed() * 0x9E3779B97F4A7C15L
                + state.floor() * 0xBF58476D1CE4E5B9L
                + salt * 0x94D049BB133111EBL;
        return Rng.of(mixed);
    }

    /** Итог спуска: для экрана результата и для симулятора. */
    public record RunSummary(long seed, HeroPath path, int floorsCleared, int totalFloors,
                             RunPhase phase, int hp, int maxHp, Loadout loadout,
                             List<RewardCard> taken) {
    }

    /** Бой этажа: новое состояние спуска и лента событий для проигрывания. */
    public record Fight(RunState state, CombatEngine.BattleResult result) {
    }
}
