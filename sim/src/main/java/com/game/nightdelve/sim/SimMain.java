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
import com.game.nightdelve.core.content.HeroPath;
import com.game.nightdelve.core.content.Technique;
import com.game.nightdelve.core.run.DelveRun;
import com.game.nightdelve.core.run.RewardCard;
import com.game.nightdelve.core.run.RewardOffer;
import com.game.nightdelve.core.run.RunPhase;
import com.game.nightdelve.core.run.RunState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Headless-прогон боёв: баланс проверяется числом, а не ощущением.
 *
 * <pre>
 * gradlew :sim:run --args="--battles 1000 --seed 1"
 * gradlew :sim:run --args="--run --battles 500 --seed 1 --policy balanced"
 * gradlew :sim:run --args="--matrix --battles 50 --loadouts 40 --seed 1"
 * gradlew :sim:run --args="--trace --enemy ashheart --techniques ember-slash,gale-cut,bone-break,frost-lance --charms bloodthirst,thick-hide,keen-eye,swift-step"
 * </pre>
 */
public final class SimMain {

    private static final CombatEngine ENGINE = new CombatEngine();

    private SimMain() {
    }

    public static void main(String[] args) {
        Options options = Options.parse(args);
        ContentLibrary content = new ContentLoader().load();
        if (options.run) {
            runRuns(content, options);
            return;
        }
        if (options.matrix) {
            runMatrix(content, options);
            return;
        }
        if (options.trace) {
            runTrace(content, options);
            return;
        }
        HeroPath path = options.paths(content).get(0);
        Loadout loadout = options.loadout(content, path);

        System.out.printf("Nightdelve — симулятор, %d боёв, seed %d, путь %s (%s)%n",
                options.battles, options.seed, path.name(), path.id());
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

            var hero = com.game.nightdelve.core.combat.Combatant.hero(path.profile(), loadout);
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

            BattleAnalysis analysis = BattleAnalysis.of(result.events(), path.id());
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
                "  %-22s побед %5.1f%% (%d/%d)%n",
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
     * Забег целиком: сколько этажей проходит сборка и докуда доходит.
     *
     * <p>Политика выбора награды — единственное, что отличает прогоны друг от
     * друга: {@code first} берёт первую карту, {@code random} — по seed,
     * {@code balanced} лечится, когда больно, иначе берёт технику.
     */
    private static void runRuns(ContentLibrary content, Options options) {
        DelveRun delve = new DelveRun(content.plan(), content);
        List<HeroPath> paths = options.paths(content);
        int total = content.plan().totalFloors();
        int runs = Math.max(1, options.battles);

        if (paths.size() > 1) {
            System.out.printf("Nightdelve — сравнение путей, %d прогонов на путь, seed %d, "
                            + "политика %s%n", runs, options.seed, options.policy);
            System.out.printf("этажей в спуске: %d%n%n", total);
            List<PathStats> stats = new ArrayList<>();
            for (HeroPath path : paths) {
                stats.add(playPath(delve, content, path, options));
            }
            System.out.printf("%-26s %-14s %-10s %-8s%n", "путь", "глубина", "побед", "лимит");
            for (PathStats s : stats) {
                System.out.printf(Locale.ROOT, "%-26s %5.2f из %-4d %6.1f%%   %d%n",
                        s.path().name(), s.averageDepth(), total, s.winPercent(), s.timeouts());
            }
            double min = stats.stream().mapToDouble(PathStats::averageDepth).min().orElse(0);
            double max = stats.stream().mapToDouble(PathStats::averageDepth).max().orElse(0);
            System.out.printf(Locale.ROOT,
                    "разброс средней глубины: %.2f этажа (SC-002: не больше 2)%n", max - min);
            return;
        }

        HeroPath path = paths.get(0);
        boolean sampledBuilds = options.builds > 1;
        System.out.printf("Nightdelve — забег, %d прогонов, seed %d, политика %s, путь %s (%s)%n",
                runs, options.seed, options.policy, path.name(), path.id());
        if (sampledBuilds) {
            System.out.printf("стартовые сборки: %d случайных из контента%n", options.builds);
        } else {
            System.out.println("стартовая сборка: " + describe(options.loadout(content, path)));
        }
        System.out.printf("этажей в спуске: %d%n", total);

        long started = System.nanoTime();
        PathStats stats = playPath(delve, content, path, options);
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        System.out.printf(Locale.ROOT, "средняя глубина: %.2f из %d%n",
                stats.averageDepth(), total);
        System.out.printf(Locale.ROOT, "побед (пройден весь спуск): %.1f%% (%d/%d)%n",
                stats.winPercent(), stats.wins(), runs);
        System.out.printf(Locale.ROOT, "боёв по лимиту действий: %d%n", stats.timeouts());
        System.out.println("средний HP на входе в этаж:");
        for (int floor = 1; floor <= total; floor++) {
            if (stats.hpCount()[floor] == 0) {
                continue;
            }
            System.out.printf(Locale.ROOT, "  этаж %2d: %5.1f  (боёв %d)%n",
                    floor, (double) stats.hpSum()[floor] / stats.hpCount()[floor],
                    stats.hpCount()[floor]);
        }
        System.out.println("распределение по пройденным этажам:");
        for (int floor = 0; floor <= total; floor++) {
            int count = stats.depth().getOrDefault(floor, 0);
            if (count == 0) {
                continue;
            }
            System.out.printf(Locale.ROOT, "  %2d этажей: %5d  %5.1f%%  %s%n",
                    floor, count, 100.0 * count / runs, bar(100.0 * count / runs));
        }
        System.out.printf("время: %d мс%n", elapsedMs);
    }

    /** Один путь целиком: прогоны, награды и итог каждого спуска. */
    private static PathStats playPath(DelveRun delve, ContentLibrary content, HeroPath path,
                                      Options options) {
        int runs = Math.max(1, options.battles);
        int total = content.plan().totalFloors();
        Loadout start = options.loadout(content, path);
        boolean sampledBuilds = options.builds > 1;

        Map<Integer, Integer> depth = new TreeMap<>();
        long[] hpSum = new long[total + 2];
        int[] hpCount = new int[total + 2];
        int totalCleared = 0;
        int wins = 0;
        int timeouts = 0;

        for (int i = 0; i < runs; i++) {
            long runSeed = options.seed + i;
            Loadout build = sampledBuilds
                    ? sampleLoadout(content.techniques(), content.charms(),
                    new Random(options.seed * 7919L + i))
                    : start;
            RunState state = delve.start(runSeed, path, build);
            int guard = 0;
            while (state.active() && guard++ < 500) {
                if (state.phase() == RunPhase.REWARD) {
                    RewardOffer offer = delve.offer(state);
                    int card = chooseCard(offer, state, delve.maxHp(state),
                            options.policy, runSeed);
                    int slot = chooseSlot(offer.cards().get(card), state);
                    state = delve.claim(state, offer, card, slot);
                } else {
                    hpSum[state.floor()] += state.hp();
                    hpCount[state.floor()]++;
                    DelveRun.Fight fight = delve.fight(state);
                    if (fight.result().outcome() == Outcome.DEFEAT_TIMEOUT) {
                        timeouts++;
                    }
                    state = fight.state();
                }
            }
            DelveRun.RunSummary summary = delve.summary(state);
            depth.merge(summary.floorsCleared(), 1, Integer::sum);
            totalCleared += summary.floorsCleared();
            if (summary.phase() == RunPhase.VICTORIOUS) {
                wins++;
            }
        }
        return new PathStats(path, runs, totalCleared, wins, timeouts, depth, hpSum, hpCount);
    }

    /** Итог прогонов одного пути: глубина, победы и HP по этажам. */
    private record PathStats(HeroPath path, int runs, int totalCleared, int wins, int timeouts,
                             Map<Integer, Integer> depth, long[] hpSum, int[] hpCount) {

        double averageDepth() {
            return (double) totalCleared / runs;
        }

        double winPercent() {
            return 100.0 * wins / runs;
        }
    }

    /** Выбор карты награды по политике прогона. */
    private static int chooseCard(RewardOffer offer, RunState state, int maxHp,
                                  String policy, long seed) {
        List<RewardCard> cards = offer.cards();
        if ("first".equals(policy)) {
            return 0;
        }
        if ("random".equals(policy)) {
            return Math.floorMod(seed * 31 + state.floor(), cards.size());
        }
        if ("support".equals(policy)) {
            // Слабая сборка: техники не берём вообще, только пассивки и лечение.
            for (int i = 0; i < cards.size(); i++) {
                if (cards.get(i).kind() == RewardCard.RewardKind.CHARM) {
                    return i;
                }
            }
            for (int i = 0; i < cards.size(); i++) {
                if (cards.get(i).kind() == RewardCard.RewardKind.HEAL) {
                    return i;
                }
            }
            return 0;
        }
        boolean hurt = state.hp() * 100 < maxHp * 55;
        if (hurt) {
            for (int i = 0; i < cards.size(); i++) {
                if (cards.get(i).kind() == RewardCard.RewardKind.HEAL) {
                    return i;
                }
            }
        }
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).kind() == RewardCard.RewardKind.TECHNIQUE) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Слот для техники: самый слабый по грубой оценке. Так прогон не застревает
     * на одной и той же первой технике и показывает потолок сборки.
     */
    private static int chooseSlot(RewardCard card, RunState state) {
        if (card.kind() != RewardCard.RewardKind.TECHNIQUE) {
            return 0;
        }
        int bestSlot = 0;
        int bestValue = Integer.MAX_VALUE;
        List<Technique> techniques = state.loadout().techniques();
        for (int i = 0; i < techniques.size(); i++) {
            Technique technique = techniques.get(i);
            int value = technique.damagePercent() + technique.healPercent() * 2
                    + (technique.status() == null ? 0 : 15);
            if (value < bestValue) {
                bestValue = value;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /**
     * Матрица баланса: выборка сборок 4+4 против врага. Полный перебор
     * (12 choose 4 × 8 choose 4) слишком велик, поэтому сборки берутся
     * детерминированной выборкой, а число прогонов задаётся аргументами.
     */
    private static void runMatrix(ContentLibrary content, Options options) {
        List<Technique> all = content.techniques();
        List<Charm> charms = content.charms();
        int runs = Math.max(1, options.battles);
        int samples = Math.max(1, options.loadouts);

        System.out.printf("Nightdelve — матрица баланса, %d сборок × %d прогонов, seed %d%n",
                samples, runs, options.seed);

        List<EnemyTemplate> enemies = options.enemy == null
                ? content.enemies()
                : List.of(content.enemy(options.enemy).orElseThrow());

        for (EnemyTemplate enemyTemplate : enemies) {
            Random random = new Random(options.seed * 131L + enemyTemplate.id().hashCode());
            List<Row> rows = new ArrayList<>();
            for (int sample = 0; sample < samples; sample++) {
                Loadout loadout = sampleLoadout(all, charms, random);
                rows.add(new Row(loadout, winPercent(content, loadout,
                        enemyTemplate, options.seed + sample * 1000L, runs)));
            }

            rows.sort(java.util.Comparator.comparingDouble(Row::winPercent));
            long viable = rows.stream().filter(r -> r.winPercent() >= 50.0).count();
            double median = rows.get(rows.size() / 2).winPercent();

            System.out.printf("%n=== %s (%s) HP %d%n",
                    enemyTemplate.name(), enemyTemplate.element(), enemyTemplate.maxHp());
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

    /** Четыре разные техники и четыре разных амулета из выборки. */
    private static Loadout sampleLoadout(List<Technique> techniques, List<Charm> charms,
                                         Random random) {
        List<Technique> techPool = new ArrayList<>(techniques);
        java.util.Collections.shuffle(techPool, random);
        List<Charm> charmPool = new ArrayList<>(charms);
        java.util.Collections.shuffle(charmPool, random);
        return new Loadout(
                techPool.subList(0, Loadout.TECHNIQUE_SLOTS),
                charmPool.subList(0, Math.min(Loadout.CHARM_SLOTS, charmPool.size())));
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
        HeroPath path = options.paths(content).get(0);
        Loadout loadout = options.loadout(content, path);
        EnemyTemplate template = options.enemy == null
                ? content.enemies().get(0)
                : content.enemy(options.enemy).orElseThrow();

        var hero = com.game.nightdelve.core.combat.Combatant.hero(path.profile(), loadout);
        var enemy = com.game.nightdelve.core.combat.Combatant.enemy(template,
                content.techniquesOf(template));
        var result = ENGINE.resolve(CombatState.start(options.seed, hero, enemy));

        System.out.printf("Nightdelve — трассировка, seed %d%n", options.seed);
        System.out.printf("%s: HP %d, атака %d, защита %d, скорость %d, крит %d%n",
                hero.name(), hero.maxHp(), hero.attack(), hero.defense(), hero.speed(),
                hero.critRate());
        System.out.printf("%s: HP %d, атака %d, защита %d, скорость %d, крит %d%n",
                enemy.name(), enemy.maxHp(), enemy.attack(), enemy.defense(), enemy.speed(),
                enemy.critRate());
        System.out.println();

        for (var event : result.events()) {
            switch (event) {
                case com.game.nightdelve.core.combat.CombatEvent.TurnBegan turn ->
                        System.out.printf("#%d %s%n", turn.action(), turn.actorId());
                case com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed used ->
                        System.out.printf("   %s: %s%s%n", used.actorId(), used.techniqueName(),
                                used.fallback() ? " (базовый удар)" : "");
                case com.game.nightdelve.core.combat.CombatEvent.DamageDealt hit ->
                        System.out.printf("      урон %d (стихия x%.2f, броня %d%%)%s%s, "
                                        + "у %s осталось %d/%d%n",
                                hit.amount(), hit.elementMultiplierPercent() / 100.0,
                                hit.armorPercent(),
                                hit.crit() ? " КРИТ" : "", hit.blocked() ? " БЛОК" : "",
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

        var analysis = BattleAnalysis.of(result.events(), path.id());
        System.out.printf("урон героя: %d, получено: %d, базовых ударов: %d, "
                        + "критов: %d, блоков: %d%n",
                analysis.damageDealt(), analysis.damageTaken(), analysis.fallbackAttacks(),
                analysis.critHits(), analysis.blockedHits());
        System.out.printf("по стихии: выгодных ударов %d, невыгодных %d%n",
                analysis.advantageHits(), analysis.disadvantageHits());
    }

    /** Полоска для распределения — чтобы форма была видна без графика. */
    private static String bar(double percent) {
        int length = (int) Math.round(percent / 2.0);
        return "#".repeat(Math.max(0, Math.min(50, length)));
    }

    private static String describe(Loadout loadout) {
        List<String> parts = new ArrayList<>();
        loadout.techniques().forEach(t -> parts.add(t.name()));
        loadout.charms().forEach(c -> parts.add("амулет: " + c.name()));
        return String.join(", ", parts);
    }

    /** Аргументы командной строки. */
    private record Options(int battles, long seed, String enemy, boolean matrix, boolean trace,
                           boolean run, String policy, int loadouts, int builds, String path,
                           List<String> techniques, List<String> charms) {

        static Options parse(String[] args) {
            int battles = 1000;
            long seed = 1;
            String enemy = null;
            boolean matrix = false;
            boolean trace = false;
            boolean run = false;
            String policy = "balanced";
            int loadouts = 60;
            int builds = 1;
            String path = null;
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
                    case "--run" -> run = true;
                    case "--policy" -> {
                        policy = require(key, value);
                        i++;
                    }
                    case "--builds" -> {
                        builds = Integer.parseInt(require(key, value));
                        i++;
                    }
                    case "--loadouts" -> {
                        loadouts = Integer.parseInt(require(key, value));
                        i++;
                    }
                    case "--path" -> {
                        path = require(key, value);
                        i++;
                    }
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
            return new Options(battles, seed, enemy, matrix, trace, run, policy, loadouts, builds,
                    path, techniques, charms);
        }

        /** Путь из аргумента, путь по умолчанию или все пути для {@code --path all}. */
        List<HeroPath> paths(ContentLibrary content) {
            if (path == null || path.isBlank()) {
                return List.of(content.defaultPath());
            }
            if ("all".equals(path)) {
                return content.paths();
            }
            return List.of(content.path(path)
                    .orElseThrow(() -> new IllegalArgumentException("нет пути " + path)));
        }

        Loadout loadout(ContentLibrary content, HeroPath path) {
            List<Technique> picked = techniques.isEmpty()
                    ? content.startingTechniques(path)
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
