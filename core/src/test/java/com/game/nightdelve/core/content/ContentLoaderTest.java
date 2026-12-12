package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentLoaderTest {

    @Test
    void mvpContentIsComplete() {
        ContentLibrary library = new ContentLoader().load();

        assertThat(library.techniques()).hasSize(8);
        assertThat(library.charms()).hasSize(4);
        assertThat(library.enemies()).hasSize(3);
        assertThat(library.hero().name()).isNotBlank();
    }

    @Test
    void everyEnemyTechniqueResolves() {
        ContentLibrary library = new ContentLoader().load();

        for (EnemyTemplate enemy : library.enemies()) {
            assertThat(library.techniquesOf(enemy))
                    .as("техники врага %s", enemy.id())
                    .hasSize(enemy.techniqueIds().size());
        }
    }

    @Test
    void unknownTechniqueReferenceFailsAtLoad() {
        EnemyTemplate broken = new EnemyTemplate("broken", "Сломанный", "", Element.FIRE,
                10, 10, 10, 10, 10, List.of("no-such-technique"));

        assertThatThrownBy(() -> new ContentLibrary(
                new HeroProfile("h", "h", "", Element.FIRE, 1, 1, 1, 1, 1),
                List.of(), List.of(), List.of(broken)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-such-technique");
    }

    @Test
    void duplicateTechniqueIdFails() {
        Technique a = new Technique("same", "Первая", "", Element.FIRE, 0, 10, 1, 0, null);
        Technique b = new Technique("same", "Вторая", "", Element.WATER, 0, 10, 1, 0, null);

        assertThatThrownBy(() -> new ContentLibrary(
                new HeroProfile("h", "h", "", Element.FIRE, 1, 1, 1, 1, 1),
                List.of(a, b), List.of(), List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("дубликат");
    }

    @Test
    void negativeStatFails() {
        assertThatThrownBy(() -> new Technique("bad", "Плохая", "", Element.FIRE, -1, 10, 1, 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cooldownTurns");
    }
}
