package com.example.admin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TokenPropertiesTest
{
    @Test
    @DisplayName("올바른 값으로 만들 수 있다")
    void validValues()
    {
        TokenProperties properties = new TokenProperties(Duration.ofMinutes(30), Duration.ofHours(8));

        assertThat(properties.idleTimeout()).isEqualTo(Duration.ofMinutes(30));
        assertThat(properties.maxLifetime()).isEqualTo(Duration.ofHours(8));
    }

    @Test
    @DisplayName("두 값이 같아도 된다")
    void equalValuesAreAllowed()
    {
        new TokenProperties(Duration.ofMinutes(30), Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("idle-timeout은 0이거나 음수일 수 없다")
    void idleTimeoutMustBePositive()
    {
        assertThatThrownBy(() -> new TokenProperties(Duration.ZERO, Duration.ofHours(8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TokenProperties(Duration.ofMinutes(-1), Duration.ofHours(8)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("max-lifetime이 idle-timeout보다 짧을 수 없다")
    void maxLifetimeMustNotBeShorter()
    {
        assertThatThrownBy(() -> new TokenProperties(Duration.ofMinutes(30), Duration.ofMinutes(10)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
