package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.BattleEnded;
import com.game.nightdelve.core.combat.CombatEvent.BurnTicked;
import com.game.nightdelve.core.combat.CombatEvent.DamageDealt;
import com.game.nightdelve.core.combat.CombatEvent.Healed;
import com.game.nightdelve.core.combat.CombatEvent.ShieldAbsorbed;
import com.game.nightdelve.core.combat.CombatEvent.StatusApplied;
import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;
import com.game.nightdelve.core.combat.CombatEvent.TurnBegan;
import com.game.nightdelve.core.combat.CombatEvent.UnitDefeated;
import com.game.nightdelve.core.content.Charm.CharmKind;
import com.game.nightdelve.core.content.StatusKind;
import com.game.nightdelve.core.content.Technique;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Движок автобоя. Один вызов {@link #step} — одно действие в бою, поэтому UI может
 * проигрывать события по одному, а симулятор — крутить цикл без задержек.
 *
 * <p>Порядок хода — таймлайн, а не раунды: у каждого юнита копится шкала со
 * скоростью, растущей как корень из характеристики, и действует тот, кто
 * накопил первым. Поэтому удвоение скорости даёт около +41% ходов, и шкала не
 * превращается в «кто быстрее, тот выиграл».
 *
 * <p>В свой ход боец применяет <b>первую готовую технику по кругу слотов</b>:
 * поиск начинается со слота, следующего за прошлым ходом, и идёт по кольцу.
 * Простой «первый готовый сверху» голодал бы дальние слоты — техника с
 * коротким кулдауном в начале списка всегда успевала бы раньше, и половина
 * сборки не применялась бы вообще.
 */
public final class CombatEngine {

    /** Шкала действий: юнит действует, накопив 10000. */
    public static final int ACTION_GAUGE = 10_000;

    /** Одно действие боя: новое состояние и события этого действия. */
    public record Step(CombatState state, List<CombatEvent> events) {
    }

    /** Полный результат боя. */
    public record BattleResult(long seed, Outcome outcome, int actions,
                               List<CombatEvent> events, CombatState finalState) {
    }

    public Step step(CombatState state) {
        if (state.finished()) {
            throw new IllegalStateException("бой уже завершён: " + state.outcome());
        }

        List<CombatEvent> events = new ArrayList<>();

        if (state.actions() >= state.actionLimit()) {
            CombatState done = state.withOutcome(Outcome.DEFEAT_TIMEOUT);
            events.add(new BattleEnded(Outcome.DEFEAT_TIMEOUT, state.actions()));
            return new Step(done, List.copyOf(events));
        }

        Ctx ctx = new Ctx(state, events);

        // 1. Ближайшее действие: считаем, кому раньше хватит тиков до шкалы.
        Combatant actor = null;
        long actorTicks = Long.MAX_VALUE;
        int actorSpeed = -1;
        for (Combatant unit : ctx.state.combatants()) {
            if (!unit.alive()) {
                continue;
            }
            int points = unit.speedPoints();
            long need = Math.max(0, ACTION_GAUGE - unit.actionValue());
            long ticks = need == 0 ? 0 : (need + points - 1L) / points;
            boolean better = actor == null
                    || ticks < actorTicks
                    || (ticks == actorTicks && points > actorSpeed)
                    || (ticks == actorTicks && points == actorSpeed && unit.hero() && !actor.hero());
            if (better) {
                actor = unit;
                actorTicks = ticks;
                actorSpeed = points;
            }
        }
        if (actor == null) {
            throw new IllegalStateException("нет живых юнитов");
        }

        // 2. Продвигаем шкалы на эти тики и тратим накопленное на действие.
        List<Combatant> advanced = new ArrayList<>();
        for (Combatant unit : ctx.state.combatants()) {
            advanced.add(unit.alive()
                    ? unit.withActionValue(unit.actionValue() + (int) actorTicks * unit.speedPoints())
                    : unit);
        }
        ctx.state = new CombatState(state.seed(), state.rng(), advanced, state.actions(),
                state.actionLimit(), null);
        // Снимок шкал до списания: актёр окажется на 10000, остальные — ниже.
        Map<String, Integer> gauges = new LinkedHashMap<>();
        for (Combatant unit : advanced) {
            if (unit.alive()) {
                gauges.put(unit.id(), Math.min(ACTION_GAUGE, unit.actionValue()));
            }
        }
        String actorId = actor.id();
        ctx.replace(ctx.unit(actorId).withActionValue(ctx.unit(actorId).actionValue() - ACTION_GAUGE));
        actor = ctx.unit(actorId);
        events.add(new TurnBegan(state.actions() + 1, actor.id(), actor.name(), gauges));

        // 3. Горение в начале своего хода.
        int burn = actor.statusMagnitude(StatusKind.BURN);
        if (burn > 0) {
            Combatant burned = ctx.unit(actor.id()).withHp(actor.hp() - burn).addDamageTaken(burn);
            ctx.replace(burned);
            events.add(new BurnTicked(actor.id(), burn, burned.hp()));
        }

        // 4. Тик статусов и кулдаунов: кулдаун считается в своих ходах бойца.
        ctx.replace(ctx.unit(actor.id()).tickStatuses().startTurnWithCooldowns());

        if (ctx.unit(actor.id()).hp() <= 0) {
            return finishAfterDeath(ctx, actor);
        }

        // 5. Применяем первую готовую технику, начиная со следующего слота по кругу.
        Combatant current = ctx.unit(actor.id());
        Combatant target = ctx.state.opponentOf(current.id()).orElseThrow();
        Technique chosen = chooseTechnique(current, ctx.state.actions());
        applyTechnique(ctx, current, target, chosen);

        // 6. Проверка смерти и счётчик действий.
        ctx.state = ctx.state.advanceAction();

        Combatant heroAfter = ctx.state.hero().orElseThrow();
        if (heroAfter.hp() <= 0) {
            return finish(ctx, Outcome.DEFEAT);
        }
        Combatant foeAfter = ctx.state.opponentOf(heroAfter.id()).orElseThrow();
        if (foeAfter.hp() <= 0) {
            return finish(ctx, Outcome.VICTORY);
        }
        return new Step(ctx.state, List.copyOf(ctx.events));
    }

    public BattleResult resolve(CombatState initial) {
        CombatState state = initial;
        List<CombatEvent> log = new ArrayList<>();
        while (!state.finished()) {
            Step step = step(state);
            log.addAll(step.events());
            state = step.state();
        }
        return new BattleResult(initial.seed(), state.outcome(), state.actions(),
                List.copyOf(log), state);
    }

    /**
     * Готовая техника по кругу слотов. Стартовый слот сдвигается каждый ход,
     * поэтому дальние слоты получают ход даже при коротком кулдауне первого.
     * Если всё в кулдауне — базовый удар: он есть всегда и не занимает слот.
     */
    private Technique chooseTechnique(Combatant actor, int turn) {
        List<Technique> techniques = actor.techniques();
        int size = techniques.size();
        int start = size == 0 ? 0 : Math.floorMod(turn, size);
        for (int step = 0; step < size; step++) {
            Technique technique = techniques.get((start + step) % size);
            if (actor.isReady(technique)) {
                return technique;
            }
        }
        return fallbackAttack(actor);
    }

    private Technique fallbackAttack(Combatant actor) {
        return new Technique("basic-attack", "Удар", "Обычный удар без кулдауна",
                actor.element(), 0, actor.basicAttackPower(), 1, 0, null);
    }

    private void applyTechnique(Ctx ctx, Combatant actor, Combatant target, Technique technique) {
        boolean fallback = "basic-attack".equals(technique.id());
        ctx.events.add(new TechniqueUsed(actor.id(), technique.id(), technique.name(),
                technique.element(), fallback));

        if (!fallback) {
            ctx.replace(ctx.unit(actor.id()).putOnCooldown(technique));
        }

        // Урон по ударам: каждый удар считается отдельно, со своими бросками.
        for (int hit = 0; hit < technique.hits() && technique.isDamaging(); hit++) {
            Combatant source = ctx.unit(actor.id());
            Combatant victim = ctx.unit(target.id());
            if (victim.hp() <= 0) {
                break;
            }
            int elementPercent = technique.element().multiplierPercentAgainst(victim.element());

            // Блок роллится раньше крита и отменяет его: поэтому два броска
            // снимаются всегда, даже если блок случился.
            Rng.Next blockRoll = ctx.state.rng().nextInt(100);
            Rng.Next critRoll = new Rng(blockRoll.state()).nextInt(100);
            ctx.state = ctx.state.withRng(new Rng(critRoll.state()));

            DamageMath.Strike strike = DamageMath.strike(source, victim,
                    technique.damagePercent(), elementPercent, source.ragePercent(),
                    blockRoll.asInt(), critRoll.asInt());

            dealDamage(ctx, source, victim, technique.id(), strike);
        }

        // Лечение: доля максимума, не выше запаса.
        if (technique.isHealing()) {
            Combatant healer = ctx.unit(actor.id());
            int amount = healer.maxHp() * technique.healPercent() / 100;
            int before = healer.hp();
            int after = Math.min(healer.maxHp(), before + amount);
            ctx.replace(healer.withHp(after));
            ctx.events.add(new Healed(healer.id(), after - before, after, healer.maxHp()));
        }

        // Статус на цель (щит — на себя).
        if (technique.status() != null) {
            var spec = technique.status();
            if (spec.kind() == StatusKind.SHIELD) {
                Combatant shielded = ctx.unit(actor.id()).applyStatus(spec.kind(), spec.turns(),
                        spec.magnitude());
                ctx.replace(shielded);
                ctx.events.add(new StatusApplied(shielded.id(), spec.kind(), spec.turns(),
                        spec.magnitude()));
            } else {
                Combatant affected = ctx.unit(target.id()).applyStatus(spec.kind(), spec.turns(),
                        spec.magnitude());
                ctx.replace(affected);
                ctx.events.add(new StatusApplied(affected.id(), spec.kind(), spec.turns(),
                        spec.magnitude()));
            }
        }
    }

    private void dealDamage(Ctx ctx, Combatant source, Combatant victim, String techniqueId,
                            DamageMath.Strike strike) {
        Combatant.AbsorbResult absorbed = victim.absorb(strike.amount());
        if (absorbed.absorbed() > 0) {
            ctx.replace(absorbed.target());
            ctx.events.add(new ShieldAbsorbed(victim.id(), absorbed.absorbed()));
        }

        Combatant afterShield = ctx.unit(victim.id());
        int dealt = absorbed.damageRemaining();
        Combatant wounded = afterShield.withHp(afterShield.hp() - dealt).addDamageTaken(dealt);
        Combatant striker = ctx.unit(source.id()).addDamageDealt(dealt);

        // Вампиризм.
        int lifestealPercent = striker.charmMagnitude(CharmKind.LIFESTEAL);
        if (lifestealPercent > 0 && dealt > 0) {
            int heal = Math.max(1, dealt * lifestealPercent / 100);
            int before = striker.hp();
            int after = Math.min(striker.maxHp(), before + heal);
            striker = striker.withHp(after);
            ctx.events.add(new Healed(striker.id(), after - before, after, striker.maxHp()));
        }

        ctx.replace(striker);
        ctx.replace(wounded);
        ctx.events.add(new DamageDealt(source.id(), victim.id(), techniqueId, dealt,
                strike.elementPercent(), strike.armorPercent(), strike.crit(), strike.blocked(),
                wounded.hp(), wounded.maxHp()));

        if (wounded.hp() <= 0) {
            ctx.events.add(new UnitDefeated(wounded.id(), wounded.name()));
        }
    }

    private Step finishAfterDeath(Ctx ctx, Combatant actor) {
        ctx.events.add(new UnitDefeated(actor.id(), actor.name()));
        boolean heroDied = ctx.state.hero().map(h -> h.hp() <= 0).orElse(true);
        return finish(ctx, heroDied ? Outcome.DEFEAT : Outcome.VICTORY);
    }

    private Step finish(Ctx ctx, Outcome outcome) {
        CombatState done = ctx.state.withOutcome(outcome);
        ctx.events.add(new BattleEnded(outcome, ctx.state.actions()));
        return new Step(done, List.copyOf(ctx.events));
    }

    /** Мутируемый контекст одного шага; наружу не выходит. */
    private static final class Ctx {
        private CombatState state;
        private final List<CombatEvent> events;

        private Ctx(CombatState state, List<CombatEvent> events) {
            this.state = state;
            this.events = events;
        }

        private Combatant unit(String id) {
            return state.unit(id);
        }

        private void replace(Combatant updated) {
            state = state.withUnit(updated);
        }
    }
}
