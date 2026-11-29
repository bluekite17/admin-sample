package com.example.admin.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 인터페이스만 선언하면 Spring Data가 저장·조회 구현을 만들어 준다.
 */
public interface PlayerRepository extends JpaRepository<PlayerEntity, Long>
{
}
