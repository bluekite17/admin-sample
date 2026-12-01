package com.example.admin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/userdetails-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(OperatorUserDetailsService.class)
class OperatorUserDetailsServiceTest
{
    @Autowired
    private OperatorUserDetailsService service;

    @Autowired
    private OperatorRepository operatorRepository;

    @Test
    @DisplayName("로그인 ID로 운영자를 찾아 Spring Security용 정보로 돌려준다")
    void loadsOperator()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(3, "operator01", "hash-value", OperatorLevel.OPERATOR)));

        UserDetails details = service.loadUserByUsername("operator01");

        assertThat(details.getUsername()).isEqualTo("operator01");
        assertThat(details.getPassword()).isEqualTo("hash-value");
        assertThat(details.getAuthorities()).isEmpty();
        assertThat(((OperatorPrincipal) details).operatorId()).isEqualTo(3);
    }

    @Test
    @DisplayName("비활성 운영자도 활성 상태로 돌려준다(거부는 암호 확인 뒤에 AuthService가 한다)")
    void disabledOperatorIsStillEnabledHere()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(1, "disabled01", "hash-value", OperatorLevel.DISABLED)));

        UserDetails details = service.loadUserByUsername("disabled01");

        assertThat(details.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("없는 로그인 ID는 UsernameNotFoundException이다")
    void unknownLoginId()
    {
        assertThatThrownBy(() -> service.loadUserByUsername("nobody"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    @DisplayName("로그인 ID는 대소문자를 구분한다")
    void loginIdIsCaseSensitive()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(2, "viewer01", "hash-value", OperatorLevel.VIEWER)));

        assertThatThrownBy(() -> service.loadUserByUsername("VIEWER01"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    @DisplayName("운영자 정보를 문자열로 찍어도 암호 해시는 나오지 않는다")
    void principalToStringHidesHash()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(2, "viewer01", "secret-hash-value", OperatorLevel.VIEWER)));

        assertThat(service.loadUserByUsername("viewer01").toString()).doesNotContain("secret-hash-value");
    }
}
