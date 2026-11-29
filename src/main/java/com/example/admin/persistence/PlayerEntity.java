package com.example.admin.persistence;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * players 테이블과 매핑되는 JPA 엔티티. 규칙 검증은 도메인 모델 {@link Player}가 맡고,
 * 이 클래스는 저장과 변환만 한다. 플레이어를 만드는 API가 없어 ID는 DB가 만들지 않고 직접 지정한다.
 */
@Entity
@Table(name = "players")
public class PlayerEntity
{
    @Id
    private Long id;

    @Column(nullable = false, length = 80)
    private String nickname;

    // enum 선언 순서(ordinal)의 숫자로 저장한다. 저장된 데이터의 뜻이 달라지므로
    // PlayerStatus의 값을 중간에 끼워 넣거나 순서를 바꾸지 않는다. 새 값은 맨 뒤에 추가한다.
    @Enumerated(EnumType.ORDINAL)
    @Column(nullable = false)
    private PlayerStatus status;

    @Column(nullable = false)
    private long gems;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    // JPA가 객체를 만들 때 쓰는 기본 생성자. 코드에서는 from()으로만 만든다.
    protected PlayerEntity()
    {
    }

    public static PlayerEntity from(Player player)
    {
        PlayerEntity entity = new PlayerEntity();
        entity.id = player.id();
        entity.nickname = player.nickname();
        entity.status = player.status();
        entity.gems = player.gems();
        entity.createdAt = player.createdAt();
        entity.updatedAt = player.updatedAt();
        return entity;
    }

    /** 저장된 값을 도메인 모델로 바꾼다. 이 과정에서 도메인 규칙이 다시 검증된다. */
    public Player toDomain()
    {
        return new Player(id, nickname, status, gems, createdAt, updatedAt);
    }
}
