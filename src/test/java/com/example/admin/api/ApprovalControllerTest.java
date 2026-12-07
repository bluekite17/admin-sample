package com.example.admin.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.SecurityConfig;
import com.example.admin.security.TokenStore;
import com.example.admin.security.WithOperator;
import com.example.admin.service.ApprovalService;
import com.example.admin.service.ApprovalView;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ApprovalController.class)
@Import(SecurityConfig.class)
@WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
class ApprovalControllerTest
{
    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00Z");

    @MockitoBean
    private TokenStore tokenStore;

    @MockitoBean
    private OperatorRepository operatorRepository;

    @MockitoBean
    private ApprovalService approvalService;

    @Autowired
    private MockMvc mockMvc;

    private static ApprovalView viewWithId(ApprovalRequest request, long id)
    {
        return new ApprovalView(new ApprovalRequest(id, request.type(), request.targetPlayerId(),
                request.requestedBy(), request.newStatus(), request.gemsDelta(), request.status(),
                request.requestedAt(), null, null, null), "operator01", null);
    }

    @Test
    @DisplayName("상태 변경 요청을 만들면 201과 Location, 요청 내용을 응답한다")
    void createsStatusChange() throws Exception
    {
        given(approvalService.requestApproval(3, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null))
                .willReturn(viewWithId(ApprovalRequest.statusChange(3, 7, PlayerStatus.LOCKED, T0), 12));

        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"LOCKED\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/approvals/12"))
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.type").value("STATUS_CHANGE"))
                .andExpect(jsonPath("$.targetPlayerId").value(7))
                .andExpect(jsonPath("$.newStatus").value("LOCKED"))
                .andExpect(jsonPath("$.gemsDelta").doesNotExist())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.requestedBy").value(3))
                .andExpect(jsonPath("$.requestedByLoginId").value("operator01"))
                .andExpect(jsonPath("$.requestedAt").value("2026-12-01T09:00:00Z"))
                .andExpect(jsonPath("$.decidedBy").doesNotExist())
                .andExpect(jsonPath("$.reason").doesNotExist());
    }

    @Test
    @DisplayName("재화 증감 요청은 증감량을 서비스에 넘기고 응답한다")
    void createsGemsAdjust() throws Exception
    {
        given(approvalService.requestApproval(3, ApprovalType.GEMS_ADJUST, 7L, null, -500L))
                .willReturn(viewWithId(ApprovalRequest.gemsAdjust(3, 7, -500, T0), 13));

        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-500}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gemsDelta").value(-500))
                .andExpect(jsonPath("$.newStatus").doesNotExist());
    }

    @Test
    @DisplayName("요청한 운영자는 본문이 아니라 로그인한 사용자이다")
    void requesterComesFromLogin() throws Exception
    {
        given(approvalService.requestApproval(eq(3L), any(), any(), any(), any()))
                .willReturn(viewWithId(ApprovalRequest.gemsAdjust(3, 7, 1, T0), 14));

        // 본문에 다른 운영자를 넣으면 정의되지 않은 필드라 거부된다.
        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1,\"requestedBy\":99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        verifyNoInteractions(approvalService);

        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1}"))
                .andExpect(status().isCreated());
        verify(approvalService).requestApproval(3, ApprovalType.GEMS_ADJUST, 7L, null, 1L);
    }

    @Test
    @DisplayName("값이 빠진 필드는 null로 서비스에 넘어간다(기본값 0이 아니다)")
    void missingFieldsArePassedAsNull() throws Exception
    {
        given(approvalService.requestApproval(eq(3L), isNull(), isNull(), isNull(), isNull()))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "type must not be null"));

        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("알 수 없는 종류, 깨진 본문, 본문 없음, 숫자 형식 오류는 400이고 서비스를 부르지 않는다")
    void malformedBody() throws Exception
    {
        String[] bodies = {
                "{\"type\":\"DELETE_PLAYER\",\"targetPlayerId\":7}",
                "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"BANNED\"}",
                "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":\"seven\",\"gemsDelta\":1}",
                "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1.5}",
                "{not json"
        };
        for (String body : bodies)
        {
            mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(approvalService);
    }

    @Test
    @DisplayName("서비스가 던진 404, 409, 400을 그대로 응답한다")
    void mapsServiceErrors() throws Exception
    {
        given(approvalService.requestApproval(3, ApprovalType.STATUS_CHANGE, 9L, PlayerStatus.LOCKED, null))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=9"));
        given(approvalService.requestApproval(3, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.ACTIVE, null))
                .willThrow(new DomainException(ErrorCode.CONFLICT, "Player already has status ACTIVE"));

        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":9,\"newStatus\":\"LOCKED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }
}
