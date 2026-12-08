package com.example.admin.domain.model;

import static com.example.admin.domain.DomainAssertions.assertInvalidInput;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuditLogEntryTest
{
    private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");

    @Test
    @DisplayName("올바른 값으로 변경 이력을 만들 수 있다")
    void createsWithValidValues()
    {
        AuditLogEntry entry = new AuditLogEntry(1, 2, NOW, "nickname", "hero", "legend");

        assertThat(entry.field()).isEqualTo("nickname");
        assertThat(entry.beforeValue()).isEqualTo("hero");
        assertThat(entry.afterValue()).isEqualTo("legend");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("operatorId와 targetPlayerId는 양수여야 한다")
    void rejectsNonPositiveIds(long id)
    {
        assertInvalidInput(() -> new AuditLogEntry(id, 2, NOW, "nickname", "a", "b"));
        assertInvalidInput(() -> new AuditLogEntry(1, id, NOW, "nickname", "a", "b"));
    }

    @Test
    @DisplayName("changedAt은 null일 수 없다")
    void rejectsNullChangedAt()
    {
        assertInvalidInput(() -> new AuditLogEntry(1, 2, null, "nickname", "a", "b"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("field는 비어 있을 수 없다")
    void rejectsBlankField(String field)
    {
        assertInvalidInput(() -> new AuditLogEntry(1, 2, NOW, field, "a", "b"));
    }

    @Test
    @DisplayName("변경 전후 값은 null일 수 없지만 빈 문자열은 허용한다")
    void beforeAndAfterMustNotBeNull()
    {
        assertInvalidInput(() -> new AuditLogEntry(1, 2, NOW, "nickname", null, "b"));
        assertInvalidInput(() -> new AuditLogEntry(1, 2, NOW, "nickname", "a", null));
        assertThat(new AuditLogEntry(1, 2, NOW, "nickname", "", "").beforeValue()).isEmpty();
    }

    @Test
    @DisplayName("승인자는 선택이고, 바로 한 변경은 승인자가 없다")
    void approverIsOptional()
    {
        assertThat(new AuditLogEntry(1, 2, NOW, "nickname", "a", "b").approvedBy()).isNull();
        assertThat(new AuditLogEntry(1, 2, NOW, "gems", "1", "2", null).approvedBy()).isNull();
        assertThat(new AuditLogEntry(1, 2, NOW, "gems", "1", "2", 4L).approvedBy()).isEqualTo(4L);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("승인자가 있으면 양수여야 한다")
    void approverMustBePositive(long approvedBy)
    {
        assertInvalidInput(() -> new AuditLogEntry(1, 2, NOW, "gems", "1", "2", approvedBy));
    }
}
