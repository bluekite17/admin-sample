package com.example.admin.persistence;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 개발 프로파일(dev)에서만 앱이 시작될 때 샘플 운영자를 레벨별로 1명씩 넣는다.
 * 이미 있는 ID는 건너뛴다. 암호는 평문으로 저장하지 않고 BCrypt 해시로만 저장한다.
 * 계정과 암호는 이 샘플을 위해 지어낸 값이며, 로그인을 시험해 볼 수 있도록 소스에 공개되어 있다.
 */
@Component
@Profile("dev")
public class DevOperatorSeeder implements ApplicationRunner
{
    /** 개발용 샘플 계정의 공통 암호. 운영 환경에서는 쓰지 않는 값이다. */
    public static final String SAMPLE_PASSWORD = "sample-password";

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

    public DevOperatorSeeder(OperatorRepository operatorRepository, PasswordEncoder passwordEncoder)
    {
        this.operatorRepository = operatorRepository;
        this.passwordEncoder = passwordEncoder;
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
                        sample.id(), sample.loginId(), passwordEncoder.encode(SAMPLE_PASSWORD), sample.level()))
                .map(OperatorEntity::from)
                .toList();

        operatorRepository.saveAll(missing);
        return missing.size();
    }
}
