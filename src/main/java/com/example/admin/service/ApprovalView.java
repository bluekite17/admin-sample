package com.example.admin.service;

import com.example.admin.domain.model.ApprovalRequest;

/**
 * 조회용으로 운영자의 로그인 ID를 붙인 승인 요청 한 건. 요청에는 운영자 ID만 저장되므로
 * 로그인 ID는 조회할 때 운영자 테이블에서 찾아 붙인다.
 *
 * @param requestedByLoginId 요청한 운영자의 로그인 ID. 그 운영자가 지금은 없으면 null이다.
 * @param decidedByLoginId 처리한 운영자의 로그인 ID. 처리 전이거나 그 운영자가 지금은 없으면 null이다.
 */
public record ApprovalView(ApprovalRequest request, String requestedByLoginId, String decidedByLoginId)
{
}
