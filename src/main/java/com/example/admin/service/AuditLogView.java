package com.example.admin.service;

import com.example.admin.domain.model.AuditLogEntry;

/**
 * 조회용으로 운영자의 로그인 ID를 붙인 변경 이력 한 건.
 * 이력에는 운영자 ID만 저장되므로 로그인 ID는 조회할 때 운영자 테이블에서 찾아 붙인다.
 *
 * @param operatorLoginId 변경을 한(승인을 거친 변경은 요청한) 운영자의 로그인 ID. 그 운영자가 지금은 없으면 null이다.
 * @param approvedByLoginId 승인한 운영자의 로그인 ID. 승인을 거치지 않은 변경이거나 그 운영자가 지금은 없으면 null이다.
 */
public record AuditLogView(AuditLogEntry entry, String operatorLoginId, String approvedByLoginId)
{
}
