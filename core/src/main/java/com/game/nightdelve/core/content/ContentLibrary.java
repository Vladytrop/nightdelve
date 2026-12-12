package com.game.nightdelve.core.content;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Неизменяемый снимок контента. Ссылочная целостность проверяется при загрузке:
 * враг не может ссылаться на несуществующую технику, сборка — на чужой id.
 */
public final class ContentLibrary {

    private final HeroProfile hero;
    private final Map<String, Technique> techniques;
    private final Map<String, Charm> charms;
    private final Map<String, EnemyTemplate> enemies;

    ContentLibrary(HeroProfile hero, List<Technique> techniques, List<Charm> charms,
                   List<EnemyTemplate> enemies) {
        this.hero = hero;
        this.techniques = index(techniques, Technique::id, "техника");
        this.charms = index(charms, Charm::id, "амулет");
        this.enemies = index(enemies, EnemyTemplate::id, "враг");

        for (EnemyTemplate enemy : enemies) {
            for (String techniqueId : enemy.techniqueIds()) {
                if (!this.techniques.containsKey(techniqueId)) {
                    throw new IllegalStateException("враг " + enemy.id()
                            + " ссылается на неизвестную технику " + techniqueId);
                }
            }
        }
    }

    public HeroProfile hero() {
        return hero;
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

    public Optional<Technique> technique(String id) {
        return Optional.ofNullable(techniques.get(id));
    }

    public Optional<Charm> charm(String id) {
        return Optional.ofNullable(charms.get(id));
    }

    public Optional<EnemyTemplate> enemy(String id) {
        return Optional.ofNullable(enemies.get(id));
    }

    /** Техники врага в порядке, заданном в JSON. */
    public List<Technique> techniquesOf(EnemyTemplate enemy) {
        return enemy.techniqueIds().stream()
                .map(techniques::get)
                .toList();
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
