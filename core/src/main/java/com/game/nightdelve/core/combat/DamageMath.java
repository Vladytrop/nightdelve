package com.game.nightdelve.core.combat;

/**
 * Расчёт одного удара. Всё в одном месте и в фиксированном порядке шагов, чтобы
 * разбор боя в UI сходился с числами движка без второго источника правды.
 *
 * <p>Порядок шагов намеренно жёсткий:
 * <ol>
 *   <li>база — сила атаки на коэффициент навыка;</li>
 *   <li>броня — множитель {@code ATK / (ATK + DEF)}, поэтому сила атаки входит
 *       второй раз, а защита не обнуляет удар: при равных ATK и DEF проходит
 *       половина;</li>
 *   <li>стихия — треугольник стихий;</li>
 *   <li>усиление — амулеты вроде «последнего рывка»;</li>
 *   <li>блок <b>или</b> крит — взаимоисключающие: блок роллится первым и
 *       отменяет крит;</li>
 *   <li>пол — удар не обнуляется и не уходит в отрицательное.</li>
 * </ol>
 *
 * <p>Разброса по времени здесь нет: единственная случайность — два броска
 * (блок и крит), которые приходят снаружи. Поэтому один seed даёт один бой,
 * а на экране видно ровно то, что посчитал движок.
 */
public final class DamageMath {

    /** Минимальный множитель крита: даже слабый крит сильнее обычного удара. */
    public static final int MIN_CRIT_PERCENT = 130;

    /** Блок снимает как минимум треть удара. */
    public static final int BLOCK_PERCENT = 150;

    /** Потолок шанса блока и крита: 75% хватает, чтобы механика была заметной. */
    public static final int MAX_CHANCE_PERCENT = 75;

    /** Насколько сильнее обычного бьёт крит героя по умолчанию: +50%. */
    public static final int BASE_CRIT_DAMAGE_PERCENT = 50;

    private DamageMath() {
    }

    /**
     * Итог удара. {@code armorPercent} и {@code elementPercent} нужны разбору
     * боя: игрок должен видеть, что съела броня и что добавила стихия.
     */
    public record Strike(int amount, boolean crit, boolean blocked,
                         int armorPercent, int elementPercent) {
    }

    /**
     * Считает удар.
     *
     * @param powerPercent   коэффициент навыка в процентах от силы атаки
     * @param elementPercent множитель стихии
     * @param boostPercent   усиление урона атакующего в процентах
     * @param blockRoll      бросок блока, 0..99
     * @param critRoll       бросок крита, 0..99
     */
    public static Strike strike(Combatant source, Combatant target, int powerPercent,
                                int elementPercent, int boostPercent,
                                int blockRoll, int critRoll) {
        long base = (long) source.attack() * powerPercent / 100;
        int armorPercent = armorPercent(source.attack(), target.defense());
        long damage = base * armorPercent / 100;
        damage = damage * elementPercent / 100;
        damage = damage * (100 + Math.max(0, boostPercent)) / 100;

        boolean blocked = roll(blockRoll, blockChancePercent(source, target));
        boolean crit = false;
        if (blocked) {
            damage = damage * 100 / BLOCK_PERCENT;
        } else {
            crit = roll(critRoll, critChancePercent(source, target));
            if (crit) {
                damage = damage * critMultiplierPercent(source, target) / 100;
            }
        }

        // Пол: любой удар бьёт хотя бы на единицу. Ноль урона читается как
        // поломка, а не как «очень толстая броня».
        return new Strike((int) Math.max(1, damage), crit, blocked, armorPercent, elementPercent);
    }

    /**
     * Множитель брони в процентах: {@code ATK / (ATK + DEF)}. При равных
     * ATK и DEF даёт 50, при перевесе атаки стремится к 100.
     */
    public static int armorPercent(int attack, int defense) {
        long attackValue = Math.max(1, attack);
        long defenseValue = Math.max(0, defense);
        return (int) (attackValue * 100 / (attackValue + defenseValue));
    }

    /** Шанс блока в процентах: блок цели минус точность атакующего. */
    public static int blockChancePercent(Combatant source, Combatant target) {
        int chance = target.blockRate() - source.accuracy();
        return clampChance(chance);
    }

    /** Шанс крита в процентах: крит атакующего минус сопротивление цели. */
    public static int critChancePercent(Combatant source, Combatant target) {
        int chance = source.critRate() - target.critResistance();
        return clampChance(chance);
    }

    /**
     * Множитель крита в процентах: база + бонус урона крита − сопротивление.
     * Ниже {@link #MIN_CRIT_PERCENT} не опускается.
     */
    public static int critMultiplierPercent(Combatant source, Combatant target) {
        int value = 100 + BASE_CRIT_DAMAGE_PERCENT
                + source.critDamage() - target.critResistance();
        return Math.max(MIN_CRIT_PERCENT, value);
    }

    private static int clampChance(int value) {
        return Math.max(0, Math.min(MAX_CHANCE_PERCENT, value));
    }

    /** Бросок 0..99 попадает в шанс в процентах. */
    private static boolean roll(int roll, int chancePercent) {
        return chancePercent > 0 && roll < chancePercent;
    }
}
