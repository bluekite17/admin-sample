package com.example.admin.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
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
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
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

    // ---- 조회 ----

    @Test
    @DisplayName("목록은 페이지 모양으로 응답하고, 처리된 요청의 처리 정보도 담는다")
    void listResponse() throws Exception
    {
        ApprovalRequest decided = new ApprovalRequest(12L, ApprovalType.STATUS_CHANGE, 7, 3,
                PlayerStatus.LOCKED, null, ApprovalStatus.REJECTED, T0, 4L, T0.plusSeconds(60), "재확인 필요");
        given(approvalService.getApprovals(null, 0, 20)).willReturn(new PageImpl<>(
                List.of(new ApprovalView(decided, "operator01", "supervisor01")), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/approvals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(12))
                .andExpect(jsonPath("$.items[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.items[0].requestedByLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[0].decidedBy").value(4))
                .andExpect(jsonPath("$.items[0].decidedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[0].decidedAt").value("2026-12-01T09:01:00Z"))
                .andExpect(jsonPath("$.items[0].reason").value("재확인 필요"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    @DisplayName("status와 page, size 파라미터를 서비스에 그대로 넘긴다")
    void passesFilterAndPaging() throws Exception
    {
        given(approvalService.getApprovals(ApprovalStatus.PENDING, 2, 5))
                .willReturn(new PageImpl<>(List.of(), PageRequest.of(2, 5), 0));

        mockMvc.perform(get("/api/approvals?status=PENDING&page=2&size=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.page").value(2));
        verify(approvalService).getApprovals(ApprovalStatus.PENDING, 2, 5);
    }

    @Test
    @DisplayName("알 수 없는 status나 숫자가 아닌 page는 400이고 서비스를 부르지 않는다")
    void invalidQueryParameters() throws Exception
    {
        mockMvc.perform(get("/api/approvals?status=DONE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/approvals?page=abc")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/approvals/abc")).andExpect(status().isBadRequest());
        verifyNoInteractions(approvalService);
    }

    @Test
    @DisplayName("서비스가 던진 잘못된 페이지 값은 400으로 응답한다")
    void invalidPagingFromService() throws Exception
    {
        given(approvalService.getApprovals(any(), anyInt(), eq(101)))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "size must be between 1 and 100"));

        mockMvc.perform(get("/api/approvals?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("상세 조회는 요청 한 건을 응답하고, 없으면 404이다")
    void detail() throws Exception
    {
        given(approvalService.getApproval(12)).willReturn(
                viewWithId(ApprovalRequest.gemsAdjust(3, 7, -500, T0), 12));
        given(approvalService.getApproval(99))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Approval request not found: id=99"));
        given(approvalService.getApproval(0))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "approvalId must be 1 or greater"));

        mockMvc.perform(get("/api/approvals/12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.gemsDelta").value(-500))
                .andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(get("/api/approvals/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/approvals/0"))
                .andExpect(status().isBadRequest());
    }

    // ---- 승인 ----

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("승인하면 처리된 요청을 200으로 응답하고, 승인한 운영자는 로그인한 사용자이다")
    void approves() throws Exception
    {
        ApprovalRequest approved = new ApprovalRequest(12L, ApprovalType.GEMS_ADJUST, 7, 3, null, -500L,
                ApprovalStatus.APPROVED, T0, 4L, T0.plusSeconds(60), null);
        given(approvalService.approve(4, 12)).willReturn(new ApprovalView(approved, "operator01", "supervisor01"));

        mockMvc.perform(post("/api/approvals/12/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.requestedBy").value(3))
                .andExpect(jsonPath("$.decidedBy").value(4))
                .andExpect(jsonPath("$.decidedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.decidedAt").value("2026-12-01T09:01:00Z"));
        verify(approvalService).approve(4, 12);
    }

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("서비스가 던진 404, 409, 400을 그대로 응답한다")
    void approveErrors() throws Exception
    {
        given(approvalService.approve(4, 99))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Approval request not found: id=99"));
        given(approvalService.approve(4, 13))
                .willThrow(new DomainException(ErrorCode.CONFLICT, "Approval request is already APPROVED"));
        given(approvalService.approve(4, 0))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "approvalId must be 1 or greater"));

        mockMvc.perform(post("/api/approvals/99/approve")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/approvals/13/approve"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(post("/api/approvals/0/approve")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/approvals/abc/approve")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("OPERATOR는 승인할 수 없고 서비스도 부르지 않는다")
    void operatorCannotApprove() throws Exception
    {
        mockMvc.perform(post("/api/approvals/12/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_DECIDE"));
        verifyNoInteractions(approvalService);
    }

    // ---- 거절과 취소 ----

    private static ApprovalView decided(ApprovalStatus status, long decidedBy, String reason)
    {
        ApprovalRequest request = new ApprovalRequest(12L, ApprovalType.GEMS_ADJUST, 7, 3, null, -500L,
                status, T0, decidedBy, T0.plusSeconds(60), reason);
        return new ApprovalView(request, "operator01", decidedBy == 3 ? "operator01" : "supervisor01");
    }

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("거절하면 사유와 함께 처리된 요청을 200으로 응답하고, 거절한 운영자는 로그인한 사용자이다")
    void rejects() throws Exception
    {
        given(approvalService.reject(4, 12, "재확인 필요")).willReturn(decided(ApprovalStatus.REJECTED, 4, "재확인 필요"));

        mockMvc.perform(post("/api/approvals/12/reject").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"재확인 필요\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decidedBy").value(4))
                .andExpect(jsonPath("$.reason").value("재확인 필요"));
        verify(approvalService).reject(4, 12, "재확인 필요");
    }

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("본문이 없거나 비어 있으면 사유 없이 거절한다")
    void rejectsWithoutBody() throws Exception
    {
        given(approvalService.reject(eq(4L), eq(12L), isNull())).willReturn(decided(ApprovalStatus.REJECTED, 4, null));

        mockMvc.perform(post("/api/approvals/12/reject")).andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").doesNotExist());
        mockMvc.perform(post("/api/approvals/12/reject").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        verify(approvalService, org.mockito.Mockito.times(2)).reject(eq(4L), eq(12L), isNull());
    }

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("거절 본문에 정의되지 않은 필드나 잘못된 형식이 있으면 400이고 서비스를 부르지 않는다")
    void rejectInvalidBody() throws Exception
    {
        mockMvc.perform(post("/api/approvals/12/reject").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\",\"status\":\"APPROVED\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(post("/api/approvals/12/reject").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/approvals/abc/reject")).andExpect(status().isBadRequest());
        verifyNoInteractions(approvalService);
    }

    @Test
    @WithOperator(level = OperatorLevel.SUPERVISOR, operatorId = 4)
    @DisplayName("거절에서 서비스가 던진 409, 404, 400을 그대로 응답한다")
    void rejectErrors() throws Exception
    {
        given(approvalService.reject(eq(4L), eq(13L), any()))
                .willThrow(new DomainException(ErrorCode.CONFLICT, "Approval request is already APPROVED"));
        given(approvalService.reject(eq(4L), eq(99L), any()))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Approval request not found: id=99"));
        given(approvalService.reject(eq(4L), eq(14L), any()))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "reason must be at most 200 characters"));

        mockMvc.perform(post("/api/approvals/13/reject")).andExpect(status().isConflict());
        mockMvc.perform(post("/api/approvals/99/reject")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/approvals/14/reject")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("OPERATOR는 거절할 수 없고 서비스도 부르지 않는다")
    void operatorCannotReject() throws Exception
    {
        mockMvc.perform(post("/api/approvals/12/reject"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_DECIDE"));
        verifyNoInteractions(approvalService);
    }

    @Test
    @DisplayName("취소하면 처리된 요청을 200으로 응답하고, 취소한 운영자는 로그인한 사용자이다")
    void cancels() throws Exception
    {
        given(approvalService.cancel(3, 12)).willReturn(decided(ApprovalStatus.CANCELLED, 3, null));

        mockMvc.perform(post("/api/approvals/12/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.decidedBy").value(3))
                .andExpect(jsonPath("$.decidedByLoginId").value("operator01"));
        verify(approvalService).cancel(3, 12);
    }

    @Test
    @DisplayName("취소에서 서비스가 던진 403, 409, 404를 그대로 응답한다")
    void cancelErrors() throws Exception
    {
        given(approvalService.cancel(3, 20))
                .willThrow(new DomainException(ErrorCode.ACCESS_DENIED, "Only the requester can cancel this request"));
        given(approvalService.cancel(3, 21))
                .willThrow(new DomainException(ErrorCode.CONFLICT, "Approval request is already APPROVED"));
        given(approvalService.cancel(3, 99))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Approval request not found: id=99"));

        mockMvc.perform(post("/api/approvals/20/cancel"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(post("/api/approvals/21/cancel")).andExpect(status().isConflict());
        mockMvc.perform(post("/api/approvals/99/cancel")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/approvals/abc/cancel")).andExpect(status().isBadRequest());
    }

    @Test
    @WithOperator(level = OperatorLevel.VIEWER, operatorId = 2)
    @DisplayName("VIEWER는 취소할 수 없다(요청 그룹이 없다)")
    void viewerCannotCancel() throws Exception
    {
        mockMvc.perform(post("/api/approvals/12/cancel"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_REQUEST"));
        verifyNoInteractions(approvalService);
    }
}
