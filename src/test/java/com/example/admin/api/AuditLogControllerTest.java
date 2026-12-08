package com.example.admin.api;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.SecurityConfig;
import com.example.admin.security.TokenStore;
import com.example.admin.security.WithOperator;
import com.example.admin.service.AuditLogService;
import com.example.admin.service.AuditLogView;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 요청과 응답의 모양만 본다. 서비스는 가짜로 바꾸고, 조회 그룹이 있는 VIEWER로 요청한다.
@WebMvcTest(AuditLogController.class)
@Import(SecurityConfig.class)
@WithOperator
class AuditLogControllerTest
{
    // SecurityConfig가 토큰 필터를 만들 때 필요한 빈들. 이 테스트에서는 쓰이지 않는다.
    @MockitoBean
    private TokenStore tokenStore;

    @MockitoBean
    private OperatorRepository operatorRepository;

    @MockitoBean
    private AuditLogService auditLogService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("이력을 페이지 응답으로 돌려주고 대상 플레이어는 응답에 싣지 않는다")
    void returnsPage() throws Exception
    {
        AuditLogEntry entry = new AuditLogEntry(
                3, 7, Instant.parse("2026-12-01T09:00:00Z"), "nickname", "SilentFox", "NightOwl");
        given(auditLogService.getAuditLogs(7L, 0, 20))
                .willReturn(new PageImpl<>(List.of(new AuditLogView(entry, "operator01", null)), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/players/7/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].operatorId").value(3))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[0].approvedBy").doesNotExist())
                .andExpect(jsonPath("$.items[0].approvedByLoginId").doesNotExist())
                .andExpect(jsonPath("$.items[0].field").value("nickname"))
                .andExpect(jsonPath("$.items[0].beforeValue").value("SilentFox"))
                .andExpect(jsonPath("$.items[0].afterValue").value("NightOwl"))
                .andExpect(jsonPath("$.items[0].changedAt").value("2026-12-01T09:00:00Z"))
                .andExpect(jsonPath("$.items[0].targetPlayerId").value(7))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    @DisplayName("승인을 거친 이력은 승인한 운영자의 ID와 로그인 ID도 응답한다")
    void returnsApprover() throws Exception
    {
        AuditLogEntry entry = new AuditLogEntry(
                3, 7, Instant.parse("2026-12-01T09:00:00Z"), "gems", "100", "600", 4L);
        given(auditLogService.getAuditLogs(7L, 0, 20)).willReturn(new PageImpl<>(
                List.of(new AuditLogView(entry, "operator01", "supervisor01")), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/players/7/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].operatorId").value(3))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[0].approvedBy").value(4))
                .andExpect(jsonPath("$.items[0].approvedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[0].field").value("gems"));
    }

    @Test
    @DisplayName("page와 size 파라미터를 서비스에 그대로 넘긴다")
    void passesPaging() throws Exception
    {
        given(auditLogService.getAuditLogs(7L, 2, 5))
                .willReturn(new PageImpl<>(List.of(), PageRequest.of(2, 5), 0));

        mockMvc.perform(get("/api/players/7/audit-logs").param("page", "2").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        verify(auditLogService).getAuditLogs(7L, 2, 5);
    }

    @Test
    @DisplayName("서비스의 NOT_FOUND는 404, 입력 오류는 400으로 응답한다")
    void serviceErrors() throws Exception
    {
        given(auditLogService.getAuditLogs(9L, 0, 20))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=9"));
        given(auditLogService.getAuditLogs(7L, 0, 500))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "size must be between 1 and 100"));

        mockMvc.perform(get("/api/players/9/audit-logs"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/players/7/audit-logs").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("size must be between 1 and 100"));
    }

    @Test
    @DisplayName("ID나 페이지 값이 숫자가 아니면 400이다")
    void typeMismatch() throws Exception
    {
        mockMvc.perform(get("/api/players/abc/audit-logs")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/players/7/audit-logs").param("page", "x")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/players/7/audit-logs").param("size", "x")).andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(auditLogService);
    }
}
