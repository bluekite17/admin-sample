package com.example.admin.persistence;

import com.example.admin.domain.model.PlayerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 인터페이스만 선언하면 Spring Data가 저장과 조회 구현을 만들어 준다.
 */
public interface PlayerRepository extends JpaRepository<PlayerEntity, Long>
{
    /**
     * 닉네임과 상태로 검색한다. 조건이 null이면 그 조건은 걸지 않는다.
     * pattern은 LIKE 패턴이고, 와일드카드 문자를 글자 그대로 찾을 수 있도록 '!'를 이스케이프 문자로 쓴다.
     * 전체 개수를 세는 쿼리는 Spring Data가 이 쿼리에서 만들어 준다.
     */
    @Query("""
            select p from PlayerEntity p
            where (:pattern is null or lower(p.nickname) like lower(:pattern) escape '!')
              and (:status is null or p.status = :status)
            """)
    Page<PlayerEntity> search(
            @Param("pattern") String pattern,
            @Param("status") PlayerStatus status,
            Pageable pageable);
}
