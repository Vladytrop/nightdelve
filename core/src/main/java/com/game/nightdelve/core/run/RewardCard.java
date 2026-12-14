package com.game.nightdelve.core.run;

/**
 * Карта награды: что игрок получает за пройденный этаж.
 *
 * <p>Карта уже содержит готовый текст: UI не придумывает формулировки, а
 * показывает то, что собрал `core`. Идентификатор ссылается на технику или
 * пассивку, у лечения он пустой — там важен только {@code magnitude}.
 */
public record RewardCard(RewardKind kind, String id, String title, String description,
                         int magnitude) {

    public RewardCard {
        if (kind == null) {
            throw new IllegalArgumentException("вид награды не задан");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("у карты награды нет названия");
        }
        if (description == null) {
            throw new IllegalArgumentException("у карты награды нет описания: " + title);
        }
        if (kind == RewardKind.HEAL) {
            if (magnitude < 1 || magnitude > 100) {
                throw new IllegalArgumentException("лечение вне 1..100: " + magnitude);
            }
        } else if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("карта " + kind + " без id");
        }
    }

    /** Что именно даёт карта. */
    public enum RewardKind {
        TECHNIQUE,
        CHARM,
        HEAL
    }
}
