package com.example.admin.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 서비스 테스트에서 수정 시각을 예측할 수 있도록 시각이 멈춘 시계를 준다.
 * 시계가 가리키는 시각은 밀리초 아래에 값이 더 있다. 서비스가 밀리초로 맞춰 저장하는지 확인하려는 것이고,
 * 그렇게 맞춘 결과가 {@link #NOW}다.
 */
@TestConfiguration
class FixedClockConfig
{
    /** 서비스가 저장하는 수정 시각(밀리초까지). */
    static final Instant NOW = Instant.parse("2026-12-01T09:00:00.123Z");

    @Bean
    Clock clock()
    {
        return Clock.fixed(NOW.plusNanos(456_789), ZoneOffset.UTC);
    }
}
