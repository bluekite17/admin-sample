package com.example.admin.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long>
{
    /** 한 플레이어의 변경 이력. 메서드 이름(findBy + 필드 이름)만으로 Spring Data가 쿼리를 만든다. */
    Page<AuditLogEntity> findByTargetPlayerId(long targetPlayerId, Pageable pageable);
}
