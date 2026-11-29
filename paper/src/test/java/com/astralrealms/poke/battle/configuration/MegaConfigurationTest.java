package com.astralrealms.poke.battle.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class MegaConfigurationTest {

    @Test
    void missingOrInvalidValuesReadAsNoRingAndTheDefaultRefresh() {
        assertThat(new MegaConfiguration(null, null)).isEqualTo(MegaConfiguration.NONE);
        assertThat(new MegaConfiguration(" ", Duration.ZERO)).isEqualTo(MegaConfiguration.NONE);
        assertThat(new MegaConfiguration("x", Duration.ofSeconds(-1)).refreshInterval())
                .isEqualTo(MegaConfiguration.DEFAULT_REFRESH);
    }

    @Test
    void theRingKeyIsTrimmed() {
        MegaConfiguration mega = new MegaConfiguration(" items:rare/example-ring ", Duration.ofSeconds(10));
        assertThat(mega.ringItem()).isEqualTo("items:rare/example-ring");
        assertThat(mega.refreshInterval()).isEqualTo(Duration.ofSeconds(10));
    }
}
