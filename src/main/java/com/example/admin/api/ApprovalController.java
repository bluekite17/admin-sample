package com.example.admin.api;

import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.security.OperatorPrincipal;
import com.example.admin.service.ApprovalService;
import com.example.admin.service.ApprovalView;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController
{
    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService)
    {
        this.approvalService = approvalService;
    }

    /**
     * 승인 요청을 만든다. 만들어진 요청은 PENDING이고, 이때는 플레이어가 바뀌지 않는다.
     * 201과 함께 요청을 돌려주고 Location에 그 요청의 주소를 담는다.
     * 이 API를 쓰려면 APPROVAL_REQUEST 그룹이 필요하다(SecurityConfig).
     * 요청한 운영자는 토큰으로 확인된 로그인 사용자이고, 요청 본문으로 받지 않는다.
     */
    @PostMapping
    public ResponseEntity<ApprovalResponse> createApproval(
            @AuthenticationPrincipal OperatorPrincipal principal,
            @RequestBody CreateApprovalRequest request)
    {
        ApprovalView view = approvalService.requestApproval(
                principal.operatorId(), request.type(), request.targetPlayerId(),
                request.newStatus(), request.gemsDelta());
        return ResponseEntity.created(URI.create("/api/approvals/" + view.request().id()))
                .body(ApprovalResponse.from(view));
    }

    /**
     * 승인 요청 목록. 최근 요청이 먼저 나오고, status를 주면 그 상태의 요청만 나온다(PENDING, APPROVED, REJECTED,
     * CANCELLED). 결과가 없어도 빈 목록과 함께 200이다. 잘못된 status 값은 공통 핸들러가 400으로 바꾼다.
     * 이 API를 쓰려면 APPROVAL_READ 그룹이 필요하다(SecurityConfig).
     */
    @GetMapping
    public PageResponse<ApprovalResponse> getApprovals(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size)
    {
        return PageResponse.from(approvalService.getApprovals(status, page, size), ApprovalResponse::from);
    }

    /** 승인 요청 한 건. 없으면 404이다. 이 API를 쓰려면 APPROVAL_READ 그룹이 필요하다(SecurityConfig). */
    @GetMapping("/{approvalId}")
    public ApprovalResponse getApproval(@PathVariable long approvalId)
    {
        return ApprovalResponse.from(approvalService.getApproval(approvalId));
    }

    /**
     * 승인 요청을 승인하고 요청한 변경을 플레이어에 적용한다. 본문은 없다. 승인된 요청을 200으로 돌려준다.
     * SUPERVISOR만 쓸 수 있다(APPROVAL_DECIDE 그룹, SecurityConfig). 요청한 본인이 SUPERVISOR이면 자기 요청도 승인할 수 있고(자기전결),
     * 이미 처리된 요청은 다시 처리할 수 없다(409). 플레이어가 요청한 뒤에 바뀌어 적용할 수 없는 경우도 409이고,
     * 그때 요청은 PENDING으로 남는다. 승인한 운영자는 토큰으로 확인된 로그인 사용자이다.
     */
    @PostMapping("/{approvalId}/approve")
    public ApprovalResponse approve(
            @AuthenticationPrincipal OperatorPrincipal principal,
            @PathVariable long approvalId)
    {
        return ApprovalResponse.from(approvalService.approve(principal.operatorId(), approvalId));
    }

    /**
     * 승인 요청을 거절한다. 본문은 선택이고 거절 사유(reason)만 담을 수 있다. 거절된 요청을 200으로 돌려준다.
     * SUPERVISOR만 쓸 수 있다(APPROVAL_DECIDE 그룹, SecurityConfig). 플레이어는 바뀌지 않는다.
     * 이미 처리된 요청은 409이다.
     */
    @PostMapping("/{approvalId}/reject")
    public ApprovalResponse reject(
            @AuthenticationPrincipal OperatorPrincipal principal,
            @PathVariable long approvalId,
            @RequestBody(required = false) RejectApprovalRequest request)
    {
        String reason = request == null ? null : request.reason();
        return ApprovalResponse.from(approvalService.reject(principal.operatorId(), approvalId, reason));
    }

    /**
     * 승인 요청을 취소한다. 본문은 없다. 취소된 요청을 200으로 돌려준다.
     * 요청을 만든 본인만 취소할 수 있다(다른 운영자는 403). 요청할 수 있는 그룹이면 누구나 이 API에 들어올 수 있고
     * (APPROVAL_REQUEST 그룹, SecurityConfig), 본인인지는 서비스가 확인한다. 이미 처리된 요청은 409이다.
     */
    @PostMapping("/{approvalId}/cancel")
    public ApprovalResponse cancel(
            @AuthenticationPrincipal OperatorPrincipal principal,
            @PathVariable long approvalId)
    {
        return ApprovalResponse.from(approvalService.cancel(principal.operatorId(), approvalId));
    }
}
