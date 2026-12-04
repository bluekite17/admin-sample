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
