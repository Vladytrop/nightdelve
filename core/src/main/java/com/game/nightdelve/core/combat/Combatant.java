package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.Charm.CharmKind;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.HeroProfile;
import com.game.nightdelve.core.content.StatusKind;
import com.game.nightdelve.core.content.Technique;
import com.game.nightdelve.core.element.Element;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Неизменяемый участник боя. Любое изменение возвращает новую копию — так
 * состояние боя остаётся значением, а не мешком мутируемых объектов.
 */
public record Combatant(
        String id,
        String name,
        boolean hero,
        Element element,
        int maxHp,
        int hp,
        int attack,
        int defense,
        int speed,
        int basicAttackPower,
        List<Technique> techniques,
        List<Charm> charms,
        Map<String, Integer> cooldowns,
        List<ActiveStatus> statuses,
        int actionValue,
        int damageDealt,
        int damageTaken) {

    /** Порог HP для амулета «Ярость». */
    private static final int LOW_HP_THRESHOLD_PERCENT = 40;

    public Combatant {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id юнита пуст");
        }
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(element, "element");
        techniques = List.copyOf(techniques);
        charms = List.copyOf(charms);
        cooldowns = Map.copyOf(cooldowns);
        statuses = List.copyOf(statuses);
        if (maxHp < 1) {
            throw new IllegalArgumentException("maxHp < 1 у " + id);
        }
        if (hp < 0 || hp > maxHp) {
            throw new IllegalArgumentException("hp вне 0..maxHp у " + id + ": " + hp);
        }
    }

    public static Combatant hero(HeroProfile profile, Loadout loadout) {
        int maxHp = percentUp(profile.maxHp(), charmMagnitude(loadout.charms(), CharmKind.MAX_HP));
        int speed = percentUp(profile.speed(), charmMagnitude(loadout.charms(), CharmKind.SPEED));
        return new Combatant(profile.id(), profile.name(), true, profile.element(),
                maxHp, maxHp, profile.attack(), profile.defense(), speed,
                profile.basicAttackPower(), loadout.techniques(), loadout.charms(),
                Map.of(), List.of(), 0, 0, 0);
    }

    public static Combatant enemy(EnemyTemplate template, List<Technique> techniques) {
        return new Combatant(template.id(), template.name(), false, template.element(),
                template.maxHp(), template.maxHp(), template.attack(), template.defense(),
                template.speed(), template.basicAttackPower(), techniques, List.of(),
                Map.of(), List.of(), 0, 0, 0);
    }

    public boolean alive() {
        return hp > 0;
    }

    /** Скорость с учётом амулетов и замедления, но не ниже 10% базы. */
    public int effectiveSpeed() {
        int slowed = percentDown(speed, statusMagnitude(StatusKind.SLOW));
        return Math.max(1, slowed);
    }

    public int charmMagnitude(CharmKind kind) {
        return charms.stream().filter(c -> c.kind() == kind).mapToInt(Charm::magnitude).sum();
    }

    public boolean hasCharm(CharmKind kind) {
        return charms.stream().anyMatch(c -> c.kind() == kind);
    }

    public Optional<ActiveStatus> status(StatusKind kind) {
        return statuses.stream().filter(s -> s.kind() == kind).findFirst();
    }

    public boolean hasStatusFor(StatusKind kind) {
        return statuses.stream().anyMatch(s -> s.kind() == kind);
    }

    public int statusMagnitude(StatusKind kind) {
        return status(kind).map(ActiveStatus::magnitude).orElse(0);
    }

    public int shield() {
        return status(StatusKind.SHIELD).map(ActiveStatus::magnitude).orElse(0);
    }

    /** Готовность техники: без записи в кулдаунах — готова. */
    public boolean isReady(Technique technique) {
        return cooldowns.getOrDefault(technique.id(), 0) <= 0;
    }

    public Combatant withHp(int newHp) {
        int clamped = Math.max(0, Math.min(maxHp, newHp));
        return new Combatant(id, name, hero, element, maxHp, clamped, attack, defense, speed,
                basicAttackPower, techniques, charms, cooldowns, statuses, actionValue,
                damageDealt, damageTaken);
    }

    public Combatant withActionValue(int newValue) {
        return new Combatant(id, name, hero, element, maxHp, hp, attack, defense, speed,
                basicAttackPower, techniques, charms, cooldowns, statuses, newValue,
                damageDealt, damageTaken);
    }

    public Combatant addDamageDealt(int amount) {
        return new Combatant(id, name, hero, element, maxHp, hp, attack, defense, speed,
                basicAttackPower, techniques, charms, cooldowns, statuses, actionValue,
                damageDealt + amount, damageTaken);
    }

    public Combatant addDamageTaken(int amount) {
        return new Combatant(id, name, hero, element, maxHp, hp, attack, defense, speed,
                basicAttackPower, techniques, charms, cooldowns, statuses, actionValue,
                damageDealt, damageTaken + amount);
    }

    /** Ставит кулдаун всем использованным техникам и уменьшает остальные на один ход. */
    public Combatant startTurnWithCooldowns() {
        Map<String, Integer> next = new HashMap<>();
        cooldowns.forEach((key, value) -> {
            if (value > 1) {
                next.put(key, value - 1);
            }
        });
        return withCooldowns(next);
    }

    public Combatant putOnCooldown(Technique technique) {
        Map<String, Integer> next = new HashMap<>(cooldowns);
        next.put(technique.id(), technique.cooldownTurns());
        return withCooldowns(next);
    }

    public Combatant withCooldowns(Map<String, Integer> next) {
        return new Combatant(id, name, hero, element, maxHp, hp, attack, defense, speed,
                basicAttackPower, techniques, charms, next, statuses, actionValue,
                damageDealt, damageTaken);
    }

    /**
     * Накладывает статус. Одинаковые статусы не складываются: остаётся более
     * сильный, длительность обновляется до большей.
     */
    public Combatant applyStatus(StatusKind kind, int turns, int magnitude) {
        List<ActiveStatus> next = new ArrayList<>(statuses);
        for (int i = 0; i < next.size(); i++) {
            ActiveStatus current = next.get(i);
            if (current.kind() == kind) {
                int value = kind == StatusKind.SHIELD
                        ? current.magnitude() + magnitude
                        : Math.max(current.magnitude(), magnitude);
                next.set(i, new ActiveStatus(kind, Math.max(current.turnsLeft(), turns), value));
                return withStatuses(next);
            }
        }
        next.add(new ActiveStatus(kind, turns, magnitude));
        return withStatuses(next);
    }

    /** Уменьшает длительность статусов в начале своего хода и убирает истёкшие. */
    public Combatant tickStatuses() {
        List<ActiveStatus> next = new ArrayList<>();
        for (ActiveStatus status : statuses) {
            ActiveStatus ticked = status.tickDown();
            if (ticked.turnsLeft() >= 1) {
                next.add(ticked);
            }
        }
        return withStatuses(next);
    }

    /** Тратит щит на поглощение урона. Возвращает юнита и остаток урона. */
    public AbsorbResult absorb(int incoming) {
        Optional<ActiveStatus> shield = status(StatusKind.SHIELD);
        if (shield.isEmpty()) {
            return new AbsorbResult(this, incoming, 0);
        }
        int absorbed = Math.min(incoming, shield.get().magnitude());
        int rest = incoming - absorbed;
        List<ActiveStatus> next = new ArrayList<>(statuses);
        next.removeIf(s -> s.kind() == StatusKind.SHIELD);
        if (shield.get().magnitude() - absorbed > 0) {
            next.add(new ActiveStatus(StatusKind.SHIELD, shield.get().turnsLeft(),
                    shield.get().magnitude() - absorbed));
        }
        return new AbsorbResult(withStatuses(next), rest, absorbed);
    }

    public Combatant withStatuses(List<ActiveStatus> next) {
        return new Combatant(id, name, hero, element, maxHp, hp, attack, defense, speed,
                basicAttackPower, techniques, charms, cooldowns, next, actionValue,
                damageDealt, damageTaken);
    }

    /** Множитель урона от амулета «Ярость». */
    public int ragePercent() {
        boolean low = (long) hp * 100 <= (long) maxHp * LOW_HP_THRESHOLD_PERCENT;
        return low ? charmMagnitude(CharmKind.LOW_HP_DAMAGE) : 0;
    }

    private static int percentUp(int value, int percent) {
        return value + value * percent / 100;
    }

    private static int percentDown(int value, int percent) {
        return value - value * Math.min(percent, 90) / 100;
    }

    private static int charmMagnitude(List<Charm> charms, CharmKind kind) {
        return charms.stream().filter(c -> c.kind() == kind).mapToInt(Charm::magnitude).sum();
    }

    /** Результат поглощения урона щитом. */
    public record AbsorbResult(Combatant target, int damageRemaining, int absorbed) {
    }
}
