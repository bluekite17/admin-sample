package com.example.admin.persistence;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * operators 테이블과 매핑되는 JPA 엔티티. 운영자를 만드는 API가 없어 ID는 직접 지정한다.
 */
@Entity
@Table(name = "operators")
public class OperatorEntity
{
    @Id
    private Long id;

    // 같은 로그인 ID가 둘 이상 생기지 않도록 DB에서도 막는다.
    @Column(nullable = false, unique = true, length = 50)
    private String loginId;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    // 레벨은 선언 순서가 아니라 OperatorLevel이 정한 10단위 코드(0, 10, 20, 30)로 저장한다.
    @Convert(converter = OperatorLevelConverter.class)
    @Column(nullable = false)
    private OperatorLevel level;

    protected OperatorEntity()
    {
    }

    public static OperatorEntity from(Operator operator)
    {
        OperatorEntity entity = new OperatorEntity();
        entity.id = operator.id();
        entity.loginId = operator.loginId();
        entity.passwordHash = operator.passwordHash();
        entity.level = operator.level();
        return entity;
    }

    public Operator toDomain()
    {
        return new Operator(id, loginId, passwordHash, level);
    }
}
