package com.game.nightdelve.core.run;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Предложение награды за пройденный этаж: ровно три карты.
 *
 * <p>Среди карт всегда есть техника и всегда есть карта не-техника: выбор
 * «взять ещё урона или выживаемости» должен стоять на каждом этаже, иначе
 * награда превращается в «нажми, чтобы продолжить».
 */
public record RewardOffer(int floor, List<RewardCard> cards) {

    public static final int CARDS = 3;

    public RewardOffer {
        if (floor < 1) {
            throw new IllegalArgumentException("награда не на этаже: " + floor);
        }
        if (cards == null || cards.size() != CARDS) {
            throw new IllegalArgumentException("в награде должно быть " + CARDS + " карты");
        }
        cards = List.copyOf(cards);
        Set<String> keys = new HashSet<>();
        for (RewardCard card : cards) {
            if (!keys.add(card.kind() + ":" + card.id() + ":" + card.magnitude())) {
                throw new IllegalArgumentException("карта повторяется: " + card.title());
            }
        }
        boolean hasTechnique = cards.stream()
                .anyMatch(c -> c.kind() == RewardCard.RewardKind.TECHNIQUE);
        boolean hasOther = cards.stream()
                .anyMatch(c -> c.kind() != RewardCard.RewardKind.TECHNIQUE);
        if (!hasTechnique || !hasOther) {
            throw new IllegalArgumentException("в награде нужны и техника, и карта другого вида");
        }
    }
}
