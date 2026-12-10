package com.example.admin.persistence;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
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

    // 낙관적 잠금용 버전. 행을 바꿀 때마다 1씩 늘어난다. 읽은 뒤 다른 요청이 먼저 바꾼 행을 덮어쓰려 하면
    // 저장할 때 실패해서, 재화 증감 같은 "읽고 계산해서 쓰는" 변경이 서로를 덮어쓰는 일(lost update)을 막는다.
    // 새 행을 만들 때는 비어 있어야 새 행으로 취급되므로 원시 타입이 아니라 Long으로 둔다.
    @Version
    private Long version;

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

    /**
     * 바뀐 값(닉네임, 상태, 재화, 수정 시각)을 이 행에 반영한다. 읽어 온 엔티티에 반영해서 저장해야 읽을 때의
     * 버전이 함께 검사된다. {@link #from}으로 새로 만든 엔티티를 저장하면 버전을 알 수 없어 검사가 되지 않는다.
     * 번호와 만든 시각은 한번 정해지면 바뀌지 않으므로 건드리지 않는다.
     */
    public void updateFrom(Player player)
    {
        this.nickname = player.nickname();
        this.status = player.status();
        this.gems = player.gems();
        this.updatedAt = player.updatedAt();
    }

    /** 저장된 값을 도메인 모델로 바꾼다. 이 과정에서 도메인 규칙이 다시 검증된다. */
    public Player toDomain()
    {
        return new Player(id, nickname, status, gems, createdAt, updatedAt);
    }
}
