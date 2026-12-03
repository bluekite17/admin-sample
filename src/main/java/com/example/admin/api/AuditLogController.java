package com.example.admin.api;

import com.example.admin.service.AuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/players/{playerId}/audit-logs")
public class AuditLogController
{
    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService)
    {
        this.auditLogService = auditLogService;
    }

    /**
     * 플레이어의 변경 이력을 최근 순으로 페이지 단위로 조회한다. 이력이 없으면 빈 목록과 함께 200이고,
     * 없는 플레이어는 404다. 이 API를 쓰려면 AUDIT_LOG_READ 그룹이 필요하다(SecurityConfig).
     */
    @GetMapping
    public PageResponse<AuditLogResponse> getAuditLogs(
            @PathVariable long playerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size)
    {
        return PageResponse.from(auditLogService.getAuditLogs(playerId, page, size), AuditLogResponse::from);
    }
}
