package com.game.nightdelve.sim;

import com.game.nightdelve.core.combat.BattleAnalysis;
import com.game.nightdelve.core.combat.CombatEngine;
import com.game.nightdelve.core.combat.CombatState;
import com.game.nightdelve.core.combat.Loadout;
import com.game.nightdelve.core.combat.Outcome;
import com.game.nightdelve.core.content.Charm;
import com.game.nightdelve.core.content.ContentLibrary;
import com.game.nightdelve.core.content.ContentLoader;
import com.game.nightdelve.core.content.EnemyTemplate;
import com.game.nightdelve.core.content.Technique;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Headless-прогон боёв: баланс проверяется числом, а не ощущением.
 *
 * <pre>
 * gradlew :sim:run --args="--battles 1000 --seed 1"
 * gradlew :sim:run --args="--battles 500 --enemy frost-warden --techniques ember-slash,gale-cut,bone-break,frost-lance --charms bloodthirst,thick-hide"
 * </pre>
 */
public final class SimMain {

    private static final CombatEngine ENGINE = new CombatEngine();

    private SimMain() {
    }

    public static void main(String[] args) {
        Options options = Options.parse(args);
        ContentLibrary content = new ContentLoader().load();
        if (options.matrix) {
            runMatrix(content, options);
            return;
        }
        if (options.trace) {
            runTrace(content, options);
            return;
        }
        Loadout loadout = options.loadout(content);

        System.out.printf("Nightdelve — симулятор, %d боёв, seed %d%n",
                options.battles, options.seed);
        System.out.println("сборка: " + describe(loadout));

        Map<String, Integer> damageByTechnique = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, int[]> perEnemy = new LinkedHashMap<>();
        int victories = 0;
        int timeouts = 0;
        int totalActions = 0;

        long started = System.nanoTime();
        for (int i = 0; i < options.battles; i++) {
            long seed = options.seed + i;
            EnemyTemplate enemyTemplate = options.enemy == null
                    ? content.enemies().get(i % content.enemies().size())
                    : content.enemy(options.enemy).orElseThrow();

            var hero = com.game.nightdelve.core.combat.Combatant.hero(content.hero(), loadout);
            var enemy = com.game.nightdelve.core.combat.Combatant.enemy(enemyTemplate,
                    content.techniquesOf(enemyTemplate));
            var result = ENGINE.resolve(CombatState.start(seed, hero, enemy));

            int[] tally = perEnemy.computeIfAbsent(enemyTemplate.name(), k -> new int[2]);
            tally[0]++;
            if (result.outcome().isVictory()) {
                victories++;
                tally[1]++;
            }
            if (result.outcome() == Outcome.DEFEAT_TIMEOUT) {
                timeouts++;
            }
            totalActions += result.actions();

            BattleAnalysis analysis = BattleAnalysis.of(result.events(), content.hero().id());
            analysis.damageByTechnique().forEach((id, damage) ->
                    damageByTechnique.merge(id, damage, Integer::sum));
            names.putAll(analysis.techniqueNames());
        }
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        double winRate = 100.0 * victories / options.battles;
        System.out.printf(Locale.ROOT, "побед: %.1f%% (%d/%d)%n",
                winRate, victories, options.battles);
        System.out.printf(Locale.ROOT, "по лимиту ходов: %.1f%%, средняя длина: %.1f действий%n",
                100.0 * timeouts / options.battles, (double) totalActions / options.battles);

        System.out.println("по врагам:");
        perEnemy.forEach((name, tally) -> System.out.printf(Locale.ROOT,
                "  %-18s побед %5.1f%% (%d/%d)%n",
                name, 100.0 * tally[1] / tally[0], tally[1], tally[0]));

        int totalDamage = damageByTechnique.values().stream().mapToInt(Integer::intValue).sum();
        System.out.println("урон по техникам:");
        damageByTechnique.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(entry -> System.out.printf(Locale.ROOT, "  %-14s %6d  %4.1f%%%n",
                        names.getOrDefault(entry.getKey(), entry.getKey()),
                        entry.getValue(),
                        totalDamage == 0 ? 0.0 : 100.0 * entry.getValue() / totalDamage));

        System.out.printf("время: %d мс%n", elapsedMs);
    }

    /**
     * Матрица баланса: все комбинации 4 техник и 2 амулетов против каждого врага.
     * Показывает, сколько сборок реально играбельны, а не только одну эталонную.
     */
    private static void runMatrix(ContentLibrary content, Options options) {
        List<Technique> all = content.techniques();
        List<Charm> charms = content.charms();
        int runs = Math.max(1, options.battles);

        System.out.printf("Nightdelve — матрица баланса, %d прогонов на сборку, seed %d%n",
                runs, options.seed);

        for (EnemyTemplate enemyTemplate : options.enemy == null
                ? content.enemies()
                : List.of(content.enemy(options.enemy).orElseThrow())) {

            List<Row> rows = new ArrayList<>();
            for (int a = 0; a < all.size(); a++) {
                for (int b = a + 1; b < all.size(); b++) {
                    for (int c = b + 1; c < all.size(); c++) {
                        for (int d = c + 1; d < all.size(); d++) {
                            for (int x = 0; x < charms.size(); x++) {
                                for (int y = x + 1; y < charms.size(); y++) {
                                    Loadout loadout = new Loadout(
                                            List.of(all.get(a), all.get(b), all.get(c), all.get(d)),
                                            List.of(charms.get(x), charms.get(y)));
                                    rows.add(new Row(loadout, winPercent(content, loadout,
                                            enemyTemplate, options.seed, runs)));
                                }
                            }
                        }
                    }
                }
            }

            rows.sort(java.util.Comparator.comparingDouble(Row::winPercent));
            long viable = rows.stream().filter(r -> r.winPercent() >= 50.0).count();
            double median = rows.get(rows.size() / 2).winPercent();

            System.out.printf("%n=== %s (%s)%n", enemyTemplate.name(), enemyTemplate.element());
            System.out.printf(Locale.ROOT,
                    "сборок: %d, играбельных (>=50%%): %d (%.0f%%), медиана %.0f%%, "
                            + "диапазон %.0f..%.0f%%%n",
                    rows.size(), viable, 100.0 * viable / rows.size(), median,
                    rows.get(0).winPercent(), rows.get(rows.size() - 1).winPercent());

            System.out.println("лучшие:");
            rows.subList(Math.max(0, rows.size() - 3), rows.size()).forEach(r ->
                    System.out.printf(Locale.ROOT, "  %5.0f%%  %s%n",
                            r.winPercent(), describe(r.loadout())));
            System.out.println("худшие:");
            rows.subList(0, Math.min(2, rows.size())).forEach(r ->
                    System.out.printf(Locale.ROOT, "  %5.0f%%  %s%n",
                            r.winPercent(), describe(r.loadout())));
        }
    }

    private static double winPercent(ContentLibrary content, Loadout loadout,
                                     EnemyTemplate enemyTemplate, long seed, int runs) {
        int wins = 0;
        for (int i = 0; i < runs; i++) {
            var hero = com.game.nightdelve.core.combat.Combatant.hero(content.hero(), loadout);
            var enemy = com.game.nightdelve.core.combat.Combatant.enemy(enemyTemplate,
                    content.techniquesOf(enemyTemplate));
            var result = ENGINE.resolve(CombatState.start(seed + i, hero, enemy));
            if (result.outcome().isVictory()) {
                wins++;
            }
        }
        return 100.0 * wins / runs;
    }

    /** Сборка и её процент побед. */
    private record Row(Loadout loadout, double winPercent) {
    }

    /** Один бой с полной лентой событий — для проверки чисел глазами. */
    private static void runTrace(ContentLibrary content, Options options) {
        Loadout loadout = options.loadout(content);
        EnemyTemplate template = options.enemy == null
                ? content.enemies().get(0)
                : content.enemy(options.enemy).orElseThrow();

        var hero = com.game.nightdelve.core.combat.Combatant.hero(content.hero(), loadout);
        var enemy = com.game.nightdelve.core.combat.Combatant.enemy(template,
                content.techniquesOf(template));
        var result = ENGINE.resolve(CombatState.start(options.seed, hero, enemy));

        System.out.printf("Nightdelve — трассировка, seed %d%n", options.seed);
        System.out.printf("%s: HP %d, атака %d, защита %d, скорость %d%n",
                hero.name(), hero.maxHp(), hero.attack(), hero.defense(), hero.speed());
        System.out.printf("%s: HP %d, атака %d, защита %d, скорость %d%n",
                enemy.name(), enemy.maxHp(), enemy.attack(), enemy.defense(), enemy.speed());
        System.out.println();

        for (var event : result.events()) {
            switch (event) {
                case com.game.nightdelve.core.combat.CombatEvent.TurnBegan turn ->
                        System.out.printf("#%d %s%n", turn.action(), turn.actorId());
                case com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed used ->
                        System.out.printf("   %s: %s%s%n", used.actorId(), used.techniqueName(),
                                used.fallback() ? " (базовый удар)" : "");
                case com.game.nightdelve.core.combat.CombatEvent.DamageDealt hit ->
                        System.out.printf("      урон %d (x%.2f), у %s осталось %d/%d%n",
                                hit.amount(), hit.elementMultiplierPercent() / 100.0,
                                hit.targetId(), hit.targetHpAfter(), hit.targetMaxHp());
                case com.game.nightdelve.core.combat.CombatEvent.Healed healed ->
                        System.out.printf("      лечение %d, теперь %d/%d%n",
                                healed.amount(), healed.hpAfter(), healed.maxHp());
                case com.game.nightdelve.core.combat.CombatEvent.BurnTicked burn ->
                        System.out.printf("      горение %d, осталось %d HP%n",
                                burn.amount(), burn.hpAfter());
                case com.game.nightdelve.core.combat.CombatEvent.ShieldAbsorbed shield ->
                        System.out.printf("      щит поглотил %d%n", shield.absorbed());
                case com.game.nightdelve.core.combat.CombatEvent.StatusApplied status ->
                        System.out.printf("      статус %s на %d ходов%n",
                                status.kind(), status.turns());
                case com.game.nightdelve.core.combat.CombatEvent.UnitDefeated dead ->
                        System.out.printf("   %s погиб%n", dead.name());
                case com.game.nightdelve.core.combat.CombatEvent.BattleEnded ended ->
                        System.out.printf("ИТОГ: %s за %d действий%n",
                                ended.outcome().displayName(), ended.actions());
                default -> {
                }
            }
        }

        var analysis = BattleAnalysis.of(result.events(), content.hero().id());
        System.out.printf("урон героя: %d, получено: %d, базовых ударов: %d%n",
                analysis.damageDealt(), analysis.damageTaken(), analysis.fallbackAttacks());
        System.out.printf("по стихии: выгодных ударов %d, невыгодных %d%n",
                analysis.advantageHits(), analysis.disadvantageHits());
    }

    private static String describe(Loadout loadout) {        List<String> parts = new ArrayList<>();
        loadout.techniques().forEach(t -> parts.add(t.name()));
        loadout.charms().forEach(c -> parts.add("амулет: " + c.name()));
        return String.join(", ", parts);
    }

    /** Аргументы командной строки. */
    private record Options(int battles, long seed, String enemy, boolean matrix, boolean trace,
                           List<String> techniques, List<String> charms) {

        static Options parse(String[] args) {
            int battles = 1000;
            long seed = 1;
            String enemy = null;
            boolean matrix = false;
            boolean trace = false;
            List<String> techniques = List.of();
            List<String> charms = List.of();

            for (int i = 0; i < args.length; i++) {
                String key = args[i];
                String value = i + 1 < args.length ? args[i + 1] : null;
                switch (key) {
                    case "--battles" -> {
                        battles = Integer.parseInt(require(key, value));
                        i++;
                    }
                    case "--seed" -> {
                        seed = Long.parseLong(require(key, value));
                        i++;
                    }
                    case "--enemy" -> {
                        enemy = require(key, value);
                        i++;
                    }
                    case "--matrix" -> matrix = true;
                    case "--trace" -> trace = true;
                    case "--techniques" -> {
                        techniques = List.of(require(key, value).split(","));
                        i++;
                    }
                    case "--charms" -> {
                        charms = List.of(require(key, value).split(","));
                        i++;
                    }
                    default -> throw new IllegalArgumentException("неизвестный аргумент: " + key);
                }
            }
            return new Options(battles, seed, enemy, matrix, trace, techniques, charms);
        }

        Loadout loadout(ContentLibrary content) {
            List<Technique> picked = techniques.isEmpty()
                    ? content.techniques().subList(0, Loadout.TECHNIQUE_SLOTS)
                    : techniques.stream()
                            .map(id -> content.technique(id)
                                    .orElseThrow(() -> new IllegalArgumentException(
                                            "нет техники " + id)))
                            .toList();
            List<Charm> pickedCharms = charms.isEmpty()
                    ? content.charms().subList(0, Loadout.CHARM_SLOTS)
                    : charms.stream()
                            .map(id -> content.charm(id)
                                    .orElseThrow(() -> new IllegalArgumentException(
                                            "нет амулета " + id)))
                            .toList();
            return new Loadout(picked, pickedCharms);
        }

        private static String require(String key, String value) {
            if (value == null) {
                throw new IllegalArgumentException("после " + key + " нет значения");
            }
            return value;
        }
    }
}
