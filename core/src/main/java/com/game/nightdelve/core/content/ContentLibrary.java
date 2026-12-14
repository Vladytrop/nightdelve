package com.game.nightdelve.core.content;

import com.game.nightdelve.core.run.RunPlan;
import com.game.nightdelve.core.run.RunTier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Неизменяемый снимок контента. Всё валидируется при загрузке: уникальность id,
 * ссылки врагов на техники, ссылки плана спуска на врагов. Ошибка в JSON
 * всплывает при старте, а не в середине боя.
 */
public final class ContentLibrary {

    private final List<HeroPath> paths;
    private final Map<String, HeroPath> pathsById;
    private final HeroProfile hero;
    private final Map<String, Technique> techniques;
    private final Map<String, Charm> charms;
    private final Map<String, EnemyTemplate> enemies;
    private final RunPlan plan;

    ContentLibrary(List<HeroPath> paths, List<Technique> techniques, List<Charm> charms,
                   List<EnemyTemplate> enemies, RunPlan plan) {
        if (paths == null || paths.isEmpty()) {
            throw new IllegalStateException("в контенте нет ни одного пути героя");
        }
        this.paths = List.copyOf(paths);
        this.pathsById = index(paths, HeroPath::id, "пути");
        // Первый путь — путь по умолчанию: с ним идут старые замеры и бои без выбора.
        this.hero = this.paths.get(0).profile();
        this.techniques = index(techniques, Technique::id, "техники");
        this.charms = index(charms, Charm::id, "амулеты");
        this.enemies = index(enemies, EnemyTemplate::id, "враги");
        if (plan == null) {
            throw new IllegalStateException("план спуска не задан");
        }
        this.plan = plan;

        for (HeroPath path : paths) {
            for (String techniqueId : path.startingTechniques()) {
                if (!this.techniques.containsKey(techniqueId)) {
                    throw new IllegalStateException("путь " + path.id()
                            + " ссылается на несуществующую технику " + techniqueId);
                }
            }
        }
        for (EnemyTemplate enemy : enemies) {
            for (String techniqueId : enemy.techniqueIds()) {
                if (!this.techniques.containsKey(techniqueId)) {
                    throw new IllegalStateException("враг " + enemy.id()
                            + " ссылается на несуществующую технику " + techniqueId);
                }
            }
        }
        for (String enemyId : plan.referencedEnemies()) {
            if (!this.enemies.containsKey(enemyId)) {
                throw new IllegalStateException("план спуска ссылается на неизвестного врага "
                        + enemyId);
            }
        }
        validateTiers(plan);
    }

    /**
     * Путь по умолчанию (первый в контенте). Отдельный метод оставлен, чтобы
     * старые вызовы не превращались в {@code paths().get(0)} по всему коду.
     */
    public HeroProfile hero() {
        return hero;
    }

    /** Все пути в порядке из JSON; первый — путь по умолчанию. */
    public List<HeroPath> paths() {
        return paths;
    }

    public HeroPath defaultPath() {
        return paths.get(0);
    }

    public Optional<HeroPath> path(String id) {
        return Optional.ofNullable(pathsById.get(id));
    }

    /** Стартовый набор пути в порядке слотов. */
    public List<Technique> startingTechniques(HeroPath path) {
        return path.startingTechniques().stream()
                .map(techniques::get)
                .toList();
    }

    public List<Technique> techniques() {
        return List.copyOf(techniques.values());
    }

    public List<Charm> charms() {
        return List.copyOf(charms.values());
    }

    public List<EnemyTemplate> enemies() {
        return List.copyOf(enemies.values());
    }

    public RunPlan plan() {
        return plan;
    }

    public Optional<Technique> technique(String id) {
        return Optional.ofNullable(techniques.get(id));
    }

    public Optional<Charm> charm(String id) {
        return Optional.ofNullable(charms.get(id));
    }

    public Optional<EnemyTemplate> enemy(String id) {
        return Optional.ofNullable(enemies.get(id));
    }

    /** Техники врага в порядке из JSON. */
    public List<Technique> techniquesOf(EnemyTemplate enemy) {
        return enemy.techniqueIds().stream()
                .map(techniques::get)
                .toList();
    }

    /**
     * План спуска должен быть играбельным: хотя бы два яруса и хотя бы один
     * обычный этаж в каждом, иначе «страж» оказывается единственным боем.
     */
    private static void validateTiers(RunPlan plan) {
        if (plan.tiers().size() < 2) {
            throw new IllegalStateException("в спуске меньше двух ярусов");
        }
        for (RunTier tier : plan.tiers()) {
            if (tier.floorCount() < 2) {
                throw new IllegalStateException("в ярусе " + tier.id()
                        + " меньше двух этажей: страж без обычных боёв");
            }
        }
    }

    private static <T> Map<String, T> index(List<T> items, java.util.function.Function<T, String> id,
                                            String what) {
        Map<String, T> map = new LinkedHashMap<>();
        for (T item : items) {
            if (map.putIfAbsent(id.apply(item), item) != null) {
                throw new IllegalStateException("дубликат id (" + what + "): " + id.apply(item));
            }
        }
        return java.util.Collections.unmodifiableMap(map);
    }
}
