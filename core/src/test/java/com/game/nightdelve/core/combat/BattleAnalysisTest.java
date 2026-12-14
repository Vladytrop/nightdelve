package com.game.nightdelve.core.combat;

import com.game.nightdelve.core.combat.CombatEvent.BattleEnded;
import com.game.nightdelve.core.combat.CombatEvent.DamageDealt;
import com.game.nightdelve.core.combat.CombatEvent.TechniqueUsed;
import com.game.nightdelve.core.element.Element;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BattleAnalysisTest {

    @Test
    void damageByTechniqueCountsHeroOnly() {
        List<CombatEvent> events = List.of(
                new TechniqueUsed("hero", "flame", "Пламя", Element.FIRE, false),
                new DamageDealt("hero", "enemy", "flame", 100, 130, 50, true, false, 150, 300),
                new DamageDealt("enemy", "hero", "flame", 40, 75, 80, false, true, 120, 300),
                new BattleEnded(Outcome.VICTORY, 2));

        BattleAnalysis analysis = BattleAnalysis.of(events, "hero");

        assertThat(analysis.damageByTechnique()).containsOnlyKeys("flame");
        assertThat(analysis.damageByTechnique().get("flame")).isEqualTo(100);
        assertThat(analysis.damageDealt()).isEqualTo(100);
        assertThat(analysis.damageTaken()).isEqualTo(40);
        assertThat(analysis.advantageHits()).isEqualTo(1);
        assertThat(analysis.disadvantageHits()).isZero();
        assertThat(analysis.critHits()).isEqualTo(1);
        assertThat(analysis.blockedHits()).isZero();
        assertThat(analysis.sharePercent("flame")).isEqualTo(100);
    }
}
