package com.example.admin.persistence;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 개발 프로파일(dev)에서만 앱이 시작될 때 샘플 운영자를 레벨별로 1명씩 넣는다.
 * 이미 있는 ID는 건너뛴다. 암호는 평문으로 저장하지 않고 BCrypt 해시로만 저장한다.
 * 계정은 이 샘플을 위해 지어낸 값이고, 암호는 설정(app.dev.operator-password)으로 받는다.
 * 기본값은 application-dev.properties에 공개되어 있으며 로컬 개발 전용이다. 다른 사람이 접근할 수 있는 곳에
 * dev 서버를 띄운다면 실행할 때 {@code --app.dev.operator-password=...}로 바꿔야 한다.
 */
@Component
@Profile("dev")
public class DevOperatorSeeder implements ApplicationRunner
{
    // BCrypt는 암호의 앞 72바이트까지만 쓰고, 로그인 입력도 그 길이까지만 받는다(AuthService).
    private static final int MAX_PASSWORD_BYTES = 72;

    private record Sample(long id, String loginId, OperatorLevel level)
    {
    }

    private static final List<Sample> SAMPLES = List.of(
            new Sample(1, "disabled01", OperatorLevel.DISABLED),
            new Sample(2, "viewer01", OperatorLevel.VIEWER),
            new Sample(3, "operator01", OperatorLevel.OPERATOR),
            new Sample(4, "supervisor01", OperatorLevel.SUPERVISOR));

    private final OperatorRepository operatorRepository;
    private final PasswordEncoder passwordEncoder;
    private final String password;

    /**
     * @param password 샘플 계정 4개가 함께 쓰는 암호. {@code app.dev.operator-password} 설정에서 받는다.
     *                 설정이 없으면 Spring이 시작할 때 오류를 내고, 비어 있거나 너무 길면 여기서 막는다.
     *                 암호 없는 계정이 만들어지지 않게 하려는 것이다.
     */
    public DevOperatorSeeder(
            OperatorRepository operatorRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.dev.operator-password}") String password)
    {
        if (password == null || password.isBlank())
        {
            throw new IllegalStateException("app.dev.operator-password must not be blank");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES)
        {
            throw new IllegalStateException("app.dev.operator-password must be at most 72 bytes");
        }
        this.operatorRepository = operatorRepository;
        this.passwordEncoder = passwordEncoder;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args)
    {
        seed();
    }

    /** 아직 없는 운영자만 저장하고, 새로 넣은 수를 돌려준다. */
    public int seed()
    {
        Set<Long> existing = operatorRepository.findAllById(SAMPLES.stream().map(Sample::id).toList())
                .stream()
                .map(entity -> entity.toDomain().id())
                .collect(Collectors.toSet());

        List<OperatorEntity> missing = SAMPLES.stream()
                .filter(sample -> !existing.contains(sample.id()))
                // 이미 있는 계정은 해시를 만들 필요가 없어, 없는 것만 BCrypt로 해시한다(해시는 느리게 계산된다).
                .map(sample -> new Operator(
                        sample.id(), sample.loginId(), passwordEncoder.encode(password), sample.level()))
                .map(OperatorEntity::from)
                .toList();

        operatorRepository.saveAll(missing);
        return missing.size();
    }
}
