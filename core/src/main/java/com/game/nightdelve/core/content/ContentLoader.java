package com.game.nightdelve.core.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.CollectionType;
import com.game.nightdelve.core.run.RunPlan;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Загрузка контента из classpath ({@code content/*.json}).
 *
 * <p>Любая ошибка данных превращается в исключение на старте: игра не должна
 * узнавать о битом JSON в середине боя.
 */
public final class ContentLoader {

    private static final String ROOT = "content/";

    private final ObjectMapper mapper = new ObjectMapper();

    public ContentLibrary load() {
        return load(ContentLoader.class.getClassLoader());
    }

    public ContentLibrary load(ClassLoader classLoader) {
        List<HeroPath> paths = readList(classLoader, "paths.json", HeroPath.class);
        List<Technique> techniques = readList(classLoader, "techniques.json", Technique.class);
        List<Charm> charms = readList(classLoader, "charms.json", Charm.class);
        List<EnemyTemplate> enemies = readList(classLoader, "enemies.json", EnemyTemplate.class);
        RunPlan plan = readOne(classLoader, "run.json", RunPlan.class);

        try {
            return new ContentLibrary(paths, techniques, charms, enemies, plan);
        } catch (IllegalStateException e) {
            throw new IllegalStateException("контент не загрузился: " + e.getMessage(), e);
        }
    }

    private <T> T readOne(ClassLoader classLoader, String file, Class<T> type) {
        try (InputStream in = open(classLoader, file)) {
            return mapper.readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException("не удалось прочитать " + file, e);
        }
    }

    private <T> List<T> readList(ClassLoader classLoader, String file, Class<T> type) {
        CollectionType listType = mapper.getTypeFactory().constructCollectionType(List.class, type);
        try (InputStream in = open(classLoader, file)) {
            return mapper.readValue(in, listType);
        } catch (IOException e) {
            throw new UncheckedIOException("не удалось прочитать " + file, e);
        }
    }

    private InputStream open(ClassLoader classLoader, String file) throws IOException {
        InputStream in = classLoader.getResourceAsStream(ROOT + file);
        if (in == null) {
            throw new IOException("нет файла " + ROOT + file);
        }
        return in;
    }
}
