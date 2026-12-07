package com.example.admin.persistence;

import com.example.admin.domain.model.ApprovalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequestEntity, Long>
{
    /** 특정 상태의 요청만. 메서드 이름(findBy + 필드 이름)만으로 Spring Data가 쿼리를 만든다. */
    Page<ApprovalRequestEntity> findByStatus(ApprovalStatus status, Pageable pageable);
}
