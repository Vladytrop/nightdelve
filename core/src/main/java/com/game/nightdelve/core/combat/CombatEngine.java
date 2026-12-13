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
import com.game.nightdelve.core.element.Element;

import java.util.ArrayList;

import java.util.List;

/**
 * Движок автобоя. Один вызов {@link #step} — одно действие в бою, поэтому UI может
 * проигрывать события по одному, а симулятор — крутить цикл без задержек.
 */
public final class CombatEngine {

    /** Шкала действий: юнит действует, накопив 10000. */
    public static final int ACTION_GAUGE = 10_000;

    private static final int VARIANCE_PERCENT = 10;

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

        // 1. Ближайшее действие: считаем, кому раньше хватит тиков до 10000.
        Combatant actor = null;
        long actorTicks = Long.MAX_VALUE;
        int actorSpeed = -1;
        for (Combatant unit : ctx.state.combatants()) {
            if (!unit.alive()) {
                continue;
            }
            int speed = unit.effectiveSpeed();
            long need = Math.max(0, ACTION_GAUGE - unit.actionValue());
            long ticks = need == 0 ? 0 : (need + speed - 1L) / speed;
            boolean better = actor == null
                    || ticks < actorTicks
                    || (ticks == actorTicks && speed > actorSpeed)
                    || (ticks == actorTicks && speed == actorSpeed && unit.hero() && !actor.hero());
            if (better) {
                actor = unit;
                actorTicks = ticks;
                actorSpeed = speed;
            }
        }
        if (actor == null) {
            throw new IllegalStateException("нет живых юнитов");
        }

        // 2. Продвигаем шкалы на эти тики и тратим накопленное на действие.
        List<Combatant> advanced = new ArrayList<>();
        for (Combatant unit : ctx.state.combatants()) {
            advanced.add(unit.alive()
                    ? unit.withActionValue(unit.actionValue() + (int) actorTicks * unit.effectiveSpeed())
                    : unit);
        }
        ctx.state = new CombatState(state.seed(), state.rng(), advanced, state.actions(),
                state.actionLimit(), null);
        // Снимок шкал до списания: актёр окажется на 10000, остальные — ниже.
        java.util.Map<String, Integer> gauges = new java.util.LinkedHashMap<>();
        for (Combatant unit : advanced) {
            if (unit.alive()) {
                gauges.put(unit.id(), Math.min(ACTION_GAUGE, unit.actionValue()));
            }
        }
        String actorId = actor.id();
        ctx.replace(ctx.unit(actorId).withActionValue(ctx.unit(actorId).actionValue() - ACTION_GAUGE));
        actor = ctx.unit(actorId);
        events.add(new TurnBegan(state.actions() + 1, actor.id(), actor.name(), gauges));

        // 2. Горение в начале своего хода.
        int burn = actor.statusMagnitude(StatusKind.BURN);
        if (burn > 0) {
            Combatant burned = ctx.unit(actor.id()).withHp(actor.hp() - burn).addDamageTaken(burn);
            ctx.replace(burned);
            events.add(new BurnTicked(actor.id(), burn, burned.hp()));
        }

        // 3. Тик статусов и кулдаунов.
        ctx.replace(ctx.unit(actor.id()).tickStatuses().startTurnWithCooldowns());

        if (ctx.unit(actor.id()).hp() <= 0) {
            return finishAfterDeath(ctx, actor);
        }

        // 4. Выбор и применение действия.
        Combatant current = ctx.unit(actor.id());
        Combatant target = ctx.state.opponentOf(current.id()).orElseThrow();
        Technique chosen = chooseTechnique(current, target);
        applyTechnique(ctx, current, target, chosen);

        // 5. Проверка смерти и счётчик действий.
        CombatState afterAction = ctx.state.advanceAction();
        ctx.state = afterAction;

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

    /** Кто действует: максимальная шкала, затем скорость, затем герой. */
    private Technique chooseTechnique(Combatant actor, Combatant target) {
        Technique best = null;
        int bestScore = 0;
        for (Technique technique : actor.techniques()) {
            if (!actor.isReady(technique)) {
                continue;
            }
            int score = scoreTechnique(technique, actor, target);
            if (score > bestScore) {
                bestScore = score;
                best = technique;
            }
        }
        if (best == null) {
            return fallbackAttack(actor);
        }
        return best;
    }

    /**
     * Оценка техники для ИИ. Лечение имеет смысл только при потере HP,
     * статус — только если его ещё нет, урон — с поправкой на стихию.
     */
    private int scoreTechnique(Technique technique, Combatant actor, Combatant target) {
        int score = 0;

        if (technique.isDamaging()) {
            int elementMultiplier = technique.element().multiplierPercentAgainst(target.element());
            score += technique.damagePercent() * technique.hits() * elementMultiplier / 100;
        }

        if (technique.isHealing()) {
            int missing = actor.maxHp() - actor.hp();
            if (missing <= 0) {
                if (!technique.isDamaging()) {
                    return 0;
                }
            } else {
                int amount = actor.maxHp() * technique.healPercent() / 100;
                score += Math.min(missing, amount) * 3;
            }
        }

        if (technique.status() != null) {
            boolean already = actor.hasStatusFor(technique.status().kind());
            if (already && !technique.isDamaging() && !technique.isHealing()) {
                return 0;
            }
            score += technique.isDamaging() || technique.isHealing() ? 2 : 15;
        }

        return score;
    }

    private Technique fallbackAttack(Combatant actor) {
        return new Technique("basic-attack", "Удар", "Обычный удар без кулдауна",
                actor.element(), 0, actor.basicAttackPower(), 1, 0, null);
    }

    private void applyTechnique(Ctx ctx, Combatant actor, Combatant target, Technique technique) {
        boolean fallback = "basic-attack".equals(technique.id());
        ctx.events.add(new TechniqueUsed(actor.id(), technique.id(), technique.name(),
                technique.element(), fallback));

        Combatant workingActor = ctx.unit(actor.id());
        if (!fallback) {
            workingActor = workingActor.putOnCooldown(technique);
            ctx.replace(workingActor);
        }

        // Урон по ударам: каждый удар считается отдельно, со своим разбросом.
        for (int hit = 0; hit < technique.hits() && technique.isDamaging(); hit++) {
            Combatant source = ctx.unit(actor.id());
            Combatant victim = ctx.unit(target.id());
            if (victim.hp() <= 0) {
                break;
            }
            int multiplier = technique.element().multiplierPercentAgainst(victim.element());
            Rng.Next roll = ctx.state.rng().nextInt(VARIANCE_PERCENT * 2 + 1);
            ctx.state = ctx.state.withRng(new Rng(roll.state()));

            int raw = computeDamage(source, victim, technique.damagePercent(), multiplier,
                    90 + roll.asInt());
            dealDamage(ctx, source, victim, technique.id(), raw, multiplier);
        }

        // Лечение.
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

    private int computeDamage(Combatant source, Combatant target, int powerPercent,
                              int elementMultiplier, int variancePercent) {
        long damage = (long) source.attack() * powerPercent / 100;
        damage = damage * elementMultiplier / 100;
        damage = damage * (100 + source.ragePercent()) / 100;
        damage = damage * 100 / (100 + target.defense());
        damage = damage * variancePercent / 100;
        return (int) Math.max(1, damage);
    }

    private void dealDamage(Ctx ctx, Combatant source, Combatant victim, String techniqueId,
                            int raw, int multiplier) {
        Combatant.AbsorbResult absorbed = victim.absorb(raw);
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
        ctx.events.add(new DamageDealt(source.id(), victim.id(), techniqueId, dealt, multiplier,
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
