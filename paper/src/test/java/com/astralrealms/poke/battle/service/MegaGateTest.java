package com.astralrealms.poke.battle.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.model.BattleRules;
import com.astralrealms.poke.battle.protocol.ChoiceRequest;

/**
 * Who may Mega Evolve, and when {@code move N mega} may leave this server.
 */
class MegaGateTest {

    private static final ChoiceRequest MEGA = ChoiceRequest.parse("""
            {"active":[{"moves":[
              {"id":"sparkjab","pp":0,"maxpp":24,"disabled":true},
              {"id":"leafcut","pp":12,"maxpp":16,"disabled":false}],"canMegaEvo":true}],
             "side":{"pokemon":[
              {"ident":"p1: 1","condition":"30/38","active":true},
              {"ident":"p1: 2","condition":"21/31","active":false}]},
             "rqid":2}""");

    private static final ChoiceRequest NO_MEGA = ChoiceRequest.parse("""
            {"active":[{"moves":[{"id":"leafcut","pp":12,"maxpp":16,"disabled":false}]}],
             "side":{"pokemon":[{"ident":"p1: 1","condition":"30/38","active":true}]},"rqid":3}""");

    @Test
    void thePlayerNeedsTheBattleAndTheRing() {
        BattleRules allowed = BattleRules.TRAINER.withMega(true);
        assertThat(BattleServiceImpl.playerMega(allowed, true)).isTrue();
        assertThat(BattleServiceImpl.playerMega(allowed, false)).isFalse();
        assertThat(BattleServiceImpl.playerMega(BattleRules.TRAINER, true)).isFalse();
        assertThat(BattleServiceImpl.playerMega(BattleRules.TRAINER, false)).isFalse();
    }

    @Test
    void theRingIsAnItemInTheInventory() {
        String ring = "items:rare/example-ring";
        assertThat(MegaRings.carries(Arrays.asList(null, "items:common/other", ring), ring)).isTrue();
        assertThat(MegaRings.carries(Arrays.asList(null, "items:common/other"), ring)).isFalse();
        assertThat(MegaRings.carries(List.of(), ring)).isFalse();
        // No ring configured: nobody owns it
        assertThat(MegaRings.carries(Arrays.asList(null, ""), "")).isFalse();
    }

    @Test
    void aMegaMoveOnlyLeavesWhenTheRequestOffersIt() {
        assertThat(MEGA.canMegaEvo()).isTrue();
        assertThat(BattleServiceImpl.legal(MEGA, "move 2 mega")).isTrue();
        assertThat(BattleServiceImpl.legal(MEGA, "move 2")).isTrue();
        // A disabled move, an unknown one, a typo
        assertThat(BattleServiceImpl.legal(MEGA, "move 1 mega")).isFalse();
        assertThat(BattleServiceImpl.legal(MEGA, "move 5 mega")).isFalse();
        assertThat(BattleServiceImpl.legal(MEGA, "move two mega")).isFalse();
        assertThat(BattleServiceImpl.legal(MEGA, "move 2 megax")).isFalse();
        assertThat(BattleServiceImpl.legal(MEGA, "switch 2 mega")).isFalse();

        assertThat(NO_MEGA.canMegaEvo()).isFalse();
        assertThat(BattleServiceImpl.legal(NO_MEGA, "move 1 mega")).isFalse();
        assertThat(BattleServiceImpl.legal(NO_MEGA, "move 1")).isTrue();
    }

    @Test
    void aWaitOrAForcedSwitchNeverOffersIt() {
        ChoiceRequest forced = ChoiceRequest.parse("""
                {"forceSwitch":[true],"active":[{"moves":[],"canMegaEvo":true}],"side":{"pokemon":[
                  {"ident":"p1: 1","condition":"0 fnt","active":true},
                  {"ident":"p1: 2","condition":"21/31","active":false}]},"rqid":4}""");
        assertThat(forced.canMegaEvo()).isFalse();
        ChoiceRequest waiting = ChoiceRequest.parse("""
                {"wait":true,"active":[{"moves":[{"id":"leafcut","pp":12}],"canMegaEvo":true}],"side":{"pokemon":[
                  {"ident":"p1: 1","condition":"30/38","active":true}]},"rqid":5}""");
        assertThat(waiting.canMegaEvo()).isFalse();
    }
}
