package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;

import java.util.List;
import java.util.Objects;

/**
 * Путь спускающегося: роль, числа профиля и стартовый набор техник.
 *
 * <p>Путь — это не новый класс с правилами боя, а готовый профиль героя плюс
 * четыре техники на старт. Поэтому все различия путей выражаются числами из
 * JSON, а движок боя остаётся один.
 *
 * @param role              короткая роль для карточки выбора
 * @param startingTechniques id техник в порядке слотов, ровно четыре
 */
public record HeroPath(
        String id,
        String name,
        String role,
        String description,
        Element element,
        int maxHp,
        int attack,
        int defense,
        int speed,
        int basicAttackPower,
        int critRate,
        int critDamage,
        int accuracy,
        int blockRate,
        int critResistance,
        List<String> startingTechniques) {

    public HeroPath {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id пути пуст");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name пути пуст: " + id);
        }
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("role пути пуста: " + id);
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(element, "element");
        Objects.requireNonNull(startingTechniques, "startingTechniques");
        startingTechniques = List.copyOf(startingTechniques);
        if (startingTechniques.size() != 4) {
            throw new IllegalArgumentException("у пути " + id + " должно быть четыре стартовые "
                    + "техники, а не " + startingTechniques.size());
        }
        if (startingTechniques.stream().anyMatch(t -> t == null || t.isBlank())) {
            throw new IllegalArgumentException("у пути " + id + " пустая техника в наборе");
        }
        if (startingTechniques.stream().distinct().count() != startingTechniques.size()) {
            throw new IllegalArgumentException("у пути " + id + " техники в наборе повторяются");
        }
        // Числа проверяет профиль: путь не дублирует правила валидации героя.
        // В компактном конструкторе поля ещё не присвоены, поэтому собираем
        // профиль из параметров, а не через profile().
        new HeroProfile(id, name, description, element, maxHp, attack, defense, speed,
                basicAttackPower, critRate, critDamage, accuracy, blockRate, critResistance);
    }

    /** Профиль героя, с которым путь входит в бой. */
    public HeroProfile profile() {
        return new HeroProfile(id, name, description, element, maxHp, attack, defense, speed,
                basicAttackPower, critRate, critDamage, accuracy, blockRate, critResistance);
    }
}
