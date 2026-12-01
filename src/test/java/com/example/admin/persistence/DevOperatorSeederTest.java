package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

// DevOperatorSeeder는 dev 프로파일에서만 빈이 되므로, 테스트에서도 dev를 켜 준다.
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/operator-seeder-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("dev")
@Import({DevOperatorSeeder.class, DevOperatorSeederTest.EncoderConfig.class})
class DevOperatorSeederTest
{
    // 이 슬라이스 테스트에는 SecurityConfig가 없으므로 같은 종류의 BCrypt 해시기를 직접 준다.
    @TestConfiguration
    static class EncoderConfig
    {
        @Bean
        PasswordEncoder passwordEncoder()
        {
            return new BCryptPasswordEncoder();
        }
    }

    @Autowired
    private DevOperatorSeeder seeder;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    // dev 프로파일로 컨텍스트가 뜨면 ApplicationRunner가 이미 한 번 실행되어 데이터가 들어 있다.
    // 테스트마다 비우고 시작한다. 이 삭제는 테스트 트랜잭션 안이라 테스트가 끝나면 되돌려진다.
    @BeforeEach
    void emptyOperators()
    {
        operatorRepository.deleteAllInBatch();
    }

    private List<Operator> all()
    {
        return operatorRepository.findAll().stream().map(OperatorEntity::toDomain).toList();
    }

    @Test
    @DisplayName("빈 DB에는 레벨별로 한 명씩 모두 4명이 들어간다")
    void seedsOnePerLevel()
    {
        assertThat(seeder.seed()).isEqualTo(4);

        assertThat(all()).extracting(Operator::level)
                .containsExactlyInAnyOrder(OperatorLevel.values());
        assertThat(all()).extracting(Operator::loginId).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("암호는 평문이 아니라 BCrypt 해시로 저장되고 샘플 암호와 맞는다")
    void passwordsAreStoredAsBcryptHashes()
    {
        seeder.seed();

        for (Operator operator : all())
        {
            assertThat(operator.passwordHash())
                    .doesNotContain(DevOperatorSeeder.SAMPLE_PASSWORD)
                    .startsWith("$2");
            assertThat(passwordEncoder.matches(DevOperatorSeeder.SAMPLE_PASSWORD, operator.passwordHash()))
                    .isTrue();
            assertThat(passwordEncoder.matches("wrong-password", operator.passwordHash())).isFalse();
        }
    }

    @Test
    @DisplayName("같은 암호라도 계정마다 해시가 다르다")
    void hashesDifferBetweenAccounts()
    {
        seeder.seed();

        assertThat(all()).extracting(Operator::passwordHash).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("다시 실행해도 중복으로 넣지 않는다")
    void secondRunInsertsNothing()
    {
        seeder.seed();

        assertThat(seeder.seed()).isZero();
        assertThat(operatorRepository.count()).isEqualTo(4);
    }

    @Test
    @DisplayName("이미 있는 ID는 건드리지 않고 나머지만 채운다")
    void existingOperatorIsKept()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(2, "custom", "custom-hash", OperatorLevel.SUPERVISOR)));

        assertThat(seeder.seed()).isEqualTo(3);

        Operator kept = operatorRepository.findById(2L).orElseThrow().toDomain();
        assertThat(kept.loginId()).isEqualTo("custom");
        assertThat(kept.passwordHash()).isEqualTo("custom-hash");
        assertThat(kept.level()).isEqualTo(OperatorLevel.SUPERVISOR);
    }
}
