package com.example.admin.persistence;

import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long>
{
    /** 한 플레이어의 변경 이력. 메서드 이름(findBy + 필드 이름)만으로 Spring Data가 쿼리를 만든다. */
    Page<AuditLogEntity> findByTargetPlayerId(long targetPlayerId, Pageable pageable);

    /**
     * 플레이어를 가리지 않고 이력 전체에서 조건으로 찾는다. 조건이 null이면 그 조건은 걸지 않는다.
     * 기간은 from 이상, to 미만이다(이어 붙인 기간이 겹치거나 빠지지 않는다).
     * 전체 개수를 세는 쿼리는 Spring Data가 이 쿼리에서 만들어 준다.
     */
    @Query("""
            select a from AuditLogEntity a
            where (:operatorId is null or a.operatorId = :operatorId)
              and (:targetPlayerId is null or a.targetPlayerId = :targetPlayerId)
              and (:field is null or a.field = :field)
              and (:from is null or a.changedAt >= :from)
              and (:to is null or a.changedAt < :to)
            """)
    Page<AuditLogEntity> search(
            @Param("operatorId") Long operatorId,
            @Param("targetPlayerId") Long targetPlayerId,
            @Param("field") String field,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable);
}
