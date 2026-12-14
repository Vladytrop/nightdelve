package com.game.nightdelve.core.content;

import com.game.nightdelve.core.element.Element;
import com.game.nightdelve.core.run.RunPlan;
import com.game.nightdelve.core.run.RunTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentLoaderTest {

    private static final RunPlan PLAN = new RunPlan(List.of(
            new RunTier("t1", "Ярус", 2, List.of("crawler"), "crawler"),
            new RunTier("t2", "Ярус", 2, List.of("crawler"), "crawler")), 20);

    @Test
    void contentIsComplete() {
        ContentLibrary library = new ContentLoader().load();

        assertThat(library.techniques()).hasSize(12);
        assertThat(library.charms()).hasSize(8);
        assertThat(library.enemies()).hasSize(12);
        assertThat(library.paths()).hasSize(4);
        assertThat(library.hero().name()).isNotBlank();
        assertThat(library.plan().totalFloors()).isEqualTo(10);
    }

    @Test
    void everyPathStartsWithFourExistingTechniques() {
        ContentLibrary library = new ContentLoader().load();

        for (HeroPath path : library.paths()) {
            assertThat(library.startingTechniques(path))
                    .as("стартовый набор пути %s", path.id())
                    .hasSize(4);
            assertThat(path.startingTechniques())
                    .as("набор пути %s без повторов", path.id())
                    .doesNotHaveDuplicates();
        }
        assertThat(library.paths().stream().map(HeroPath::id).distinct().count()).isEqualTo(4);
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
    void everyRunEnemyExists() {
        ContentLibrary library = new ContentLoader().load();

        for (String enemyId : library.plan().referencedEnemies()) {
            assertThat(library.enemy(enemyId)).as("враг плана %s", enemyId).isPresent();
        }
    }

    @Test
    void unknownTechniqueReferenceFailsAtLoad() {
        EnemyTemplate broken = new EnemyTemplate("broken", "Сломанный", "", Element.FIRE,
                10, 10, 10, 10, 10, List.of("no-such-technique"));

        assertThatThrownBy(() -> new ContentLibrary(
                List.of(path()), dummyTechniques(), List.of(), List.of(broken), planOf("broken")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-such-technique");
    }

    @Test
    void unknownRunEnemyFailsAtLoad() {
        assertThatThrownBy(() -> new ContentLibrary(
                List.of(path()), dummyTechniques(), List.of(), List.of(), planOf("ghost")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ghost");
    }

    @Test
    void pathWithUnknownStartingTechniqueFailsAtLoad() {
        HeroPath broken = new HeroPath("broken", "Сломанный путь", "Роль", "",
                Element.FIRE, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0,
                List.of("t1", "t2", "t3", "ghost"));

        assertThatThrownBy(() -> new ContentLibrary(
                List.of(broken), dummyTechniques(), List.of(), List.of(), planOf()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ghost");
    }

    @Test
    void duplicatePathIdFails() {
        assertThatThrownBy(() -> new ContentLibrary(
                List.of(path(), path()), dummyTechniques(), List.of(), List.of(), planOf()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("дубликат");
    }

    @Test
    void duplicateTechniqueIdFails() {
        Technique a = new Technique("same", "Первая", "", Element.FIRE, 0, 10, 1, 0, null);
        Technique b = new Technique("same", "Вторая", "", Element.WATER, 0, 10, 1, 0, null);

        assertThatThrownBy(() -> new ContentLibrary(
                List.of(path()), List.of(a, b), List.of(), List.of(), planOf()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("дубликат");
    }

    @Test
    void negativeStatFails() {
        assertThatThrownBy(() -> new Technique("bad", "Плохая", "", Element.FIRE, -1, 10, 1, 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cooldownTurns");
    }

    private static HeroPath path() {
        return new HeroPath("p", "Путь", "Роль", "", Element.FIRE,
                1, 1, 1, 1, 1, 0, 0, 0, 0, 0,
                List.of("t1", "t2", "t3", "t4"));
    }

    private static List<Technique> dummyTechniques() {
        return List.of(technique("t1"), technique("t2"), technique("t3"), technique("t4"));
    }

    private static Technique technique(String id) {
        return new Technique(id, id, "", Element.FIRE, 0, 10, 1, 0, null);
    }

    /** План, который сам по себе валиден: два яруса по два этажа. */
    private static RunPlan planOf(String... enemyIds) {
        List<String> ids = enemyIds.length == 0 ? List.of("crawler") : List.of(enemyIds);
        return new RunPlan(List.of(
                new RunTier("t1", "Ярус", 2, ids, ids.get(0)),
                new RunTier("t2", "Ярус", 2, ids, ids.get(0))), 20);
    }

    @SuppressWarnings("unused")
    private static RunPlan defaultPlan() {
        return PLAN;
    }
}
