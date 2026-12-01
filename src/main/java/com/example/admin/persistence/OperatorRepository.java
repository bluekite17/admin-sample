package com.example.admin.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OperatorRepository extends JpaRepository<OperatorEntity, Long>
{
    /** 메서드 이름(findBy + 필드 이름)만으로 Spring Data가 조회 쿼리를 만들어 준다. */
    Optional<OperatorEntity> findByLoginId(String loginId);
}
