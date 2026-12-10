package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

/**
 * Hibernate가 만든 테이블의 모양을 확인한다.
 *
 * <p>이 프로젝트의 SQLite 방언은 자동 번호(id) 컬럼이 있는 테이블에 integer 타입 컬럼이 더 있으면 id 컬럼의 타입을
 * 빠뜨린 채 테이블을 만든다. 그러면 저장해도 번호가 붙지 않아 나중에 읽어 올 수 없다.
 * 새 엔티티나 컬럼을 추가하다가 이 문제가 다시 생기면 여기서 바로 드러난다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/schema-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SchemaTest
{
    @Autowired
    private EntityManager entityManager;

    @ParameterizedTest
    @ValueSource(strings = {"audit_logs", "approval_requests"})
    @DisplayName("자동 번호를 쓰는 테이블의 id 컬럼은 integer 타입으로 만들어진다")
    void autoIncrementIdColumnIsInteger(String table)
    {
        // pragma table_info의 행: cid, name, type, notnull, dflt_value, pk
        List<?> rows = entityManager.createNativeQuery("pragma table_info(" + table + ")").getResultList();

        Object[] idColumn = rows.stream().map(row -> (Object[]) row)
                .filter(row -> "id".equals(row[1])).findFirst().orElseThrow();

        assertThat(String.valueOf(idColumn[2])).isEqualToIgnoringCase("integer");
    }

    /** 테이블의 외래 키를 "컬럼 -> 가리키는 테이블" 목록으로 읽는다. pragma foreign_key_list의 행: id, seq, table, from, to, ... */
    private List<String> foreignKeys(String table)
    {
        List<?> rows = entityManager.createNativeQuery("pragma foreign_key_list(" + table + ")").getResultList();
        return rows.stream().map(row -> (Object[]) row)
                .map(row -> row[3] + " -> " + row[2])
                .toList();
    }

    // 이 프로젝트는 DB 외래 키 없이 정합성을 코드에서 지키기로 했다(README 6절). 누가 무심코 외래 키를 넣어
    // 그 방침이 깨지지 않도록 확인한다.
    @ParameterizedTest
    @ValueSource(strings = {"audit_logs", "approval_requests"})
    @DisplayName("이력과 승인 요청에는 DB 외래 키가 없다(운영자와 플레이어는 번호로만 가리킨다)")
    void noForeignKeys(String table)
    {
        assertThat(foreignKeys(table)).isEmpty();
    }

    /** 인덱스의 컬럼을 순서대로 읽는다. pragma index_info의 행: seqno, cid, name */
    private List<String> indexColumns(String index)
    {
        List<?> rows = entityManager.createNativeQuery("pragma index_info(" + index + ")").getResultList();
        return rows.stream().map(row -> (Object[]) row).map(row -> String.valueOf(row[2])).toList();
    }

    @Test
    @DisplayName("조회 조건과 정렬에 쓰는 컬럼에 인덱스가 있다")
    void queryColumnsAreIndexed()
    {
        assertThat(indexColumns("idx_audit_logs_target_player_changed_at"))
                .containsExactly("target_player_id", "changed_at");
        // 전체 이력 검색: 운영자별 최근 순, 기간만 준 최근 순
        assertThat(indexColumns("idx_audit_logs_operator_changed_at"))
                .containsExactly("operator_id", "changed_at");
        assertThat(indexColumns("idx_audit_logs_changed_at")).containsExactly("changed_at");
        assertThat(indexColumns("idx_approval_requests_status_requested_at"))
                .containsExactly("status", "requested_at");
    }

    @Test
    @DisplayName("가리키는 운영자와 플레이어 행이 없어도 이력은 번호로 저장된다(참조 확인은 코드가 한다)")
    void auditLogIsSavedWithoutReferencedRows()
    {
        AuditLogEntity log = AuditLogEntity.from(new com.example.admin.domain.model.AuditLogEntry(
                99, 99, java.time.Instant.parse("2026-12-01T00:00:00Z"), "nickname", "a", "b"));

        entityManager.persist(log);
        entityManager.flush();

        assertThat(log.getId()).isNotNull();
    }

    @Test
    @DisplayName("승인 요청의 종류 코드 컬럼도 정수 타입이다")
    void approvalTypeColumnIsInteger()
    {
        List<?> rows = entityManager.createNativeQuery("pragma table_info(approval_requests)").getResultList();

        Object[] typeColumn = rows.stream().map(row -> (Object[]) row)
                .filter(row -> "type".equals(row[1])).findFirst().orElseThrow();

        assertThat(String.valueOf(typeColumn[2])).isIn("int", "INT", "integer", "INTEGER");
    }
}
