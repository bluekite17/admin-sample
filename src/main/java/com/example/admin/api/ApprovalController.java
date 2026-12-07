package com.example.admin.api;

import com.example.admin.security.OperatorPrincipal;
import com.example.admin.service.ApprovalService;
import com.example.admin.service.ApprovalView;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
}
