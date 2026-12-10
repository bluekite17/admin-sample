package com.example.admin.api;

import com.example.admin.service.AuditLogService;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogSearchController
{
    private final AuditLogService auditLogService;

    public AuditLogSearchController(AuditLogService auditLogService)
    {
        this.auditLogService = auditLogService;
    }

    /**
     * 플레이어를 가리지 않고 변경 이력 전체를 조건으로 찾아 최근 순으로 페이지 단위로 조회한다. 조건은 모두 선택이다.
     * 예를 들어 "이 운영자가 오늘 한 변경"은 operatorId와 기간(from, to)으로 찾는다.
     * 시각은 UTC ISO-8601(예: 2026-12-01T00:00:00Z)이고 from 이상, to 미만이다.
     * 이 API를 쓰려면 AUDIT_LOG_READ 그룹이 필요하다(SecurityConfig).
     */
    @GetMapping
    public PageResponse<AuditLogResponse> searchAuditLogs(
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) Long targetPlayerId,
            @RequestParam(required = false) String field,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size)
    {
        return PageResponse.from(
                auditLogService.searchAuditLogs(operatorId, targetPlayerId, field, from, to, page, size),
                AuditLogResponse::from);
    }
}
