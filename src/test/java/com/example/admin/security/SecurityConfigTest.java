package com.example.admin.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class SecurityConfigTest
{
    private final PasswordEncoder encoder = new SecurityConfig().passwordEncoder();

    @Test
    @DisplayName("암호 해시기는 BCrypt이다")
    void usesBcrypt()
    {
        assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
        assertThat(encoder.encode("secret")).startsWith("$2");
    }

    @Test
    @DisplayName("같은 암호도 해시는 매번 다르지만 둘 다 검증된다")
    void hashIsSaltedButVerifiable()
    {
        String first = encoder.encode("secret");
        String second = encoder.encode("secret");

        assertThat(first).isNotEqualTo(second);
        assertThat(encoder.matches("secret", first)).isTrue();
        assertThat(encoder.matches("secret", second)).isTrue();
    }

    @Test
    @DisplayName("틀린 암호는 검증되지 않는다")
    void wrongPasswordIsRejected()
    {
        assertThat(encoder.matches("other", encoder.encode("secret"))).isFalse();
    }
}
