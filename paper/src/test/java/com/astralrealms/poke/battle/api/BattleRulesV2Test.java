package com.astralrealms.poke.battle.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.model.AiBagItem;
import com.astralrealms.poke.battle.api.model.BattleRequest;
import com.astralrealms.poke.battle.api.model.BattleRules;
import com.astralrealms.poke.battle.api.model.DisconnectPolicy;
import com.astralrealms.poke.battle.api.model.TrainerOpponent;
import com.astralrealms.poke.core.team.TrainerMember;

/**
 * The v2 request API: Mega Evolution, the disconnection policy, trainer AI profiles and bags.
 */
class BattleRulesV2Test {

    private static final List<TrainerMember> TEAM = List.of(TrainerMember.of("fakemon", null, 12));

    @Test
    void rulesWithoutTheNewFieldsKeepTodaysBehaviour() {
        for (BattleRules rules : List.of(BattleRules.WILD, BattleRules.TRAINER, BattleRules.GYM,
                new BattleRules(true, false, false, 2.0)))
            assertThat(rules).extracting(BattleRules::mega, BattleRules::disconnect)
                    .containsExactly(false, DisconnectPolicy.HOLD);
        assertThat(new BattleRules(true, false, false, 1.0, true, null).disconnect()).isEqualTo(DisconnectPolicy.HOLD);
    }

    @Test
    void gymsAndTheLeagueAllowTheBag() {
        assertThat(BattleRules.GYM).isEqualTo(new BattleRules(true, false, false, 1.5));
        assertThat(BattleRules.GYM.capture()).isFalse();
        assertThat(BattleRules.GYM.flee()).isFalse();
    }

    @Test
    void withersChangeOneThingOnly() {
        BattleRules rules = BattleRules.TRAINER.withMega(true).withDisconnect(DisconnectPolicy.FORFEIT);
        assertThat(rules).isEqualTo(new BattleRules(true, false, false, 1.5, true, DisconnectPolicy.FORFEIT));
        assertThat(rules.withMega(false).disconnect()).isEqualTo(DisconnectPolicy.FORFEIT);
        assertThat(rules.withDisconnect(null)).isEqualTo(new BattleRules(true, false, false, 1.5, true,
                DisconnectPolicy.HOLD));
    }

    @Test
    void theRequestCarriesThemThroughItsOtherWithers() {
        TrainerOpponent trainer = new TrainerOpponent("Pierre", TEAM, "champion");
        BattleRequest request = BattleRequest.trainer(null, trainer, BattleRequest.GYM_FORMAT, BattleRules.TRAINER,
                        "tag")
                .withMega(true)
                .withDisconnect(DisconnectPolicy.FORFEIT)
                .withTag("other")
                .withSpots(null)
                .withLead(null);
        assertThat(request.allowMega()).isTrue();
        assertThat(request.disconnectPolicy()).isEqualTo(DisconnectPolicy.FORFEIT);
        assertThat(request.rules().experienceMultiplier()).isEqualTo(1.5);
        assertThat(request.withRules(null).rules()).isEqualTo(BattleRules.TRAINER);
        assertThat(BattleRequest.trainer(null, trainer, BattleRequest.GYM_FORMAT, BattleRules.GYM, null).allowMega())
                .isFalse();
    }

    @Test
    void aTrainerWithoutAProfilePlaysTheDefaultOne() {
        assertThat(new TrainerOpponent("Pierre", TEAM, null).ai()).isEqualTo(TrainerOpponent.DEFAULT_AI);
        assertThat(new TrainerOpponent("Pierre", TEAM, " ").ai()).isEqualTo("trainer");
        assertThat(new TrainerOpponent("Pierre", TEAM, "league").ai()).isEqualTo("league");
        assertThat(new TrainerOpponent("Pierre", TEAM, "league").withAi(null).ai()).isEqualTo("trainer");
    }

    @Test
    void aTrainerBagIsCopiedAndChecked() {
        List<AiBagItem> bag = new ArrayList<>(List.of(new AiBagItem("items:rare/example-potion", 1)));
        TrainerOpponent trainer = new TrainerOpponent("Pierre", TEAM, "champion", bag);
        bag.clear();
        assertThat(trainer.bag()).containsExactly(new AiBagItem("items:rare/example-potion", 1));
        assertThat(new TrainerOpponent("Pierre", TEAM, "champion").bag()).isEmpty();
        assertThat(trainer.withBag(null).bag()).isEmpty();
        assertThat(new TrainerOpponent("Pierre", TEAM, "champion", null).bag()).isEmpty();
        assertThatThrownBy(() -> new AiBagItem("items:rare/example-potion", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiBagItem(" ", 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
