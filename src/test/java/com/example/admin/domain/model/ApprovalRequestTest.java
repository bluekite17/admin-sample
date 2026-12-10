package com.example.admin.domain.model;

import static com.example.admin.domain.DomainAssertions.assertDomainError;
import static com.example.admin.domain.DomainAssertions.assertInvalidInput;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.exception.ErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApprovalRequestTest
{
    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);
    // 요청한 운영자, 승인하는 운영자, 대상 플레이어는 서로 다른 값으로 둔다.
    private static final long REQUESTER = 3;
    private static final long APPROVER = 4;
    private static final long PLAYER = 7;

    private static ApprovalRequest pendingStatusChange()
    {
        return ApprovalRequest.statusChange(REQUESTER, PLAYER, PlayerStatus.LOCKED, T0);
    }

    private static ApprovalRequest pendingGemsAdjust()
    {
        return ApprovalRequest.gemsAdjust(REQUESTER, PLAYER, -500, T0);
    }

    @Test
    @DisplayName("새 상태 변경 요청은 PENDING이고 처리 정보가 비어 있다")
    void newStatusChange()
    {
        ApprovalRequest request = pendingStatusChange();

        assertThat(request.id()).isNull();
        assertThat(request.type()).isEqualTo(ApprovalType.STATUS_CHANGE);
        assertThat(request.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(request.targetPlayerId()).isEqualTo(PLAYER);
        assertThat(request.requestedBy()).isEqualTo(REQUESTER);
        assertThat(request.newStatus()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(request.gemsDelta()).isNull();
        assertThat(request.requestedAt()).isEqualTo(T0);
        assertThat(request.decidedBy()).isNull();
        assertThat(request.decidedAt()).isNull();
        assertThat(request.reason()).isNull();
    }

    @Test
    @DisplayName("새 재화 증감 요청은 증감량을 갖고 상태 값은 없다")
    void newGemsAdjust()
    {
        ApprovalRequest request = pendingGemsAdjust();

        assertThat(request.type()).isEqualTo(ApprovalType.GEMS_ADJUST);
        assertThat(request.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(request.gemsDelta()).isEqualTo(-500L);
        assertThat(request.newStatus()).isNull();
    }

    @Test
    @DisplayName("종류에 맞지 않는 변경 내용은 만들 수 없다")
    void changeMustMatchType()
    {
        // STATUS_CHANGE는 새 상태가 있어야 하고 증감량은 없어야 한다.
        assertInvalidInput(() -> ApprovalRequest.statusChange(REQUESTER, PLAYER, null, T0));
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, 100L, ApprovalStatus.PENDING, T0, null, null, null));
        // GEMS_ADJUST는 0이 아닌 증감량이 있어야 하고 새 상태는 없어야 한다.
        assertInvalidInput(() -> ApprovalRequest.gemsAdjust(REQUESTER, PLAYER, 0, T0));
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.GEMS_ADJUST, PLAYER, REQUESTER,
                null, null, ApprovalStatus.PENDING, T0, null, null, null));
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.GEMS_ADJUST, PLAYER, REQUESTER,
                PlayerStatus.ACTIVE, 100L, ApprovalStatus.PENDING, T0, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("요청한 운영자와 대상 플레이어 ID는 양수여야 한다")
    void idsMustBePositive(long id)
    {
        assertInvalidInput(() -> ApprovalRequest.statusChange(id, PLAYER, PlayerStatus.LOCKED, T0));
        assertInvalidInput(() -> ApprovalRequest.statusChange(REQUESTER, id, PlayerStatus.LOCKED, T0));
        assertInvalidInput(() -> new ApprovalRequest(id, ApprovalType.GEMS_ADJUST, PLAYER, REQUESTER,
                null, 10L, ApprovalStatus.PENDING, T0, null, null, null));
    }

    @Test
    @DisplayName("요청 시각은 null일 수 없다")
    void requestedAtIsRequired()
    {
        assertInvalidInput(() -> ApprovalRequest.statusChange(REQUESTER, PLAYER, PlayerStatus.LOCKED, null));
    }

    @Test
    @DisplayName("승인하면 APPROVED가 되고 승인한 운영자와 시각이 기록된다")
    void approve()
    {
        ApprovalRequest approved = pendingGemsAdjust().approve(APPROVER, T1);

        assertThat(approved.status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(approved.decidedBy()).isEqualTo(APPROVER);
        assertThat(approved.decidedAt()).isEqualTo(T1);
        assertThat(approved.reason()).isNull();
        // 요청 내용은 그대로이다.
        assertThat(approved.gemsDelta()).isEqualTo(-500L);
        assertThat(approved.requestedBy()).isEqualTo(REQUESTER);
        assertThat(approved.requestedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("상태를 바꿔도 원래 요청 객체는 그대로이다")
    void originalIsUnchanged()
    {
        ApprovalRequest pending = pendingStatusChange();

        pending.approve(APPROVER, T1);

        assertThat(pending.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(pending.decidedBy()).isNull();
    }

    @Test
    @DisplayName("요청한 본인도 자기 요청을 승인할 수 있다(자기전결)")
    void requesterMayApproveOwnRequest()
    {
        ApprovalRequest approved = pendingStatusChange().approve(REQUESTER, T1);

        assertThat(approved.status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(approved.requestedBy()).isEqualTo(REQUESTER);
        assertThat(approved.decidedBy()).isEqualTo(REQUESTER);
    }

    @Test
    @DisplayName("거절하면 REJECTED가 되고 사유는 선택이다")
    void reject()
    {
        ApprovalRequest withReason = pendingStatusChange().reject(APPROVER, "  재확인이 필요함  ", T1);
        ApprovalRequest withoutReason = pendingStatusChange().reject(APPROVER, null, T1);

        assertThat(withReason.status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(withReason.decidedBy()).isEqualTo(APPROVER);
        assertThat(withReason.decidedAt()).isEqualTo(T1);
        assertThat(withReason.reason()).isEqualTo("재확인이 필요함");
        assertThat(withoutReason.reason()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n"})
    @DisplayName("빈 사유는 사유가 없는 것으로 본다")
    void blankReasonIsNull(String reason)
    {
        assertThat(pendingStatusChange().reject(APPROVER, reason, T1).reason()).isNull();
    }

    @Test
    @DisplayName("사유는 200자까지 허용한다")
    void reasonLengthLimit()
    {
        assertThat(pendingStatusChange().reject(APPROVER, "가".repeat(200), T1).reason()).hasSize(200);
        assertInvalidInput(() -> pendingStatusChange().reject(APPROVER, "가".repeat(201), T1));
    }

    @Test
    @DisplayName("거절한 운영자가 요청한 본인이어도 거절 자체는 할 수 있다")
    void requesterMayReject()
    {
        // 승인과 마찬가지로 요청한 본인이 거절해도 된다(자기전결). 취소는 요청한 본인만 할 수 있다.
        assertThat(pendingStatusChange().reject(REQUESTER, null, T1).status()).isEqualTo(ApprovalStatus.REJECTED);
    }

    @Test
    @DisplayName("요청한 본인은 취소할 수 있고, 취소한 운영자와 시각이 기록된다")
    void cancel()
    {
        ApprovalRequest cancelled = pendingStatusChange().cancel(REQUESTER, T1);

        assertThat(cancelled.status()).isEqualTo(ApprovalStatus.CANCELLED);
        assertThat(cancelled.decidedBy()).isEqualTo(REQUESTER);
        assertThat(cancelled.decidedAt()).isEqualTo(T1);
        assertThat(cancelled.reason()).isNull();
    }

    @Test
    @DisplayName("다른 운영자는 취소할 수 없다")
    void othersCannotCancel()
    {
        assertDomainError(ErrorCode.ACCESS_DENIED, () -> pendingStatusChange().cancel(APPROVER, T1));
    }

    @Test
    @DisplayName("끝난 요청은 승인, 거절, 취소를 다시 할 수 없다")
    void finishedRequestsCannotChange()
    {
        ApprovalRequest approved = pendingStatusChange().approve(APPROVER, T1);
        ApprovalRequest rejected = pendingStatusChange().reject(APPROVER, null, T1);
        ApprovalRequest cancelled = pendingStatusChange().cancel(REQUESTER, T1);

        for (ApprovalRequest finished : new ApprovalRequest[] {approved, rejected, cancelled})
        {
            assertDomainError(ErrorCode.CONFLICT, () -> finished.approve(5, T1.plusSeconds(1)));
            assertDomainError(ErrorCode.CONFLICT, () -> finished.reject(5, null, T1.plusSeconds(1)));
            assertDomainError(ErrorCode.CONFLICT, () -> finished.cancel(REQUESTER, T1.plusSeconds(1)));
        }
    }

    @Test
    @DisplayName("끝난 요청을 다른 운영자가 취소하려 하면 상태를 알려 주지 않고 ACCESS_DENIED이다")
    void cancelByOtherOnFinishedRequestIsDenied()
    {
        ApprovalRequest approved = pendingStatusChange().approve(APPROVER, T1);

        assertDomainError(ErrorCode.ACCESS_DENIED, () -> approved.cancel(APPROVER, T1.plusSeconds(1)));
    }

    @Test
    @DisplayName("처리 시각은 요청 시각보다 이를 수 없다")
    void decidedAtMustNotBeBeforeRequestedAt()
    {
        assertInvalidInput(() -> pendingStatusChange().approve(APPROVER, T0.minusSeconds(1)));
        // 같은 시각은 허용한다(밀리초 단위로 저장하므로 같아질 수 있다).
        assertThat(pendingStatusChange().approve(APPROVER, T0).decidedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("PENDING 요청에는 처리 정보나 사유를 둘 수 없다")
    void pendingMustNotHaveDecision()
    {
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.PENDING, T0, APPROVER, null, null));
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.PENDING, T0, null, T1, null));
        assertInvalidInput(() -> new ApprovalRequest(null, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.PENDING, T0, null, null, "reason"));
    }

    @Test
    @DisplayName("끝난 요청에는 처리한 운영자와 시각이 있어야 한다")
    void finishedMustHaveDecision()
    {
        assertInvalidInput(() -> new ApprovalRequest(1L, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.APPROVED, T0, null, T1, null));
        assertInvalidInput(() -> new ApprovalRequest(1L, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.APPROVED, T0, APPROVER, null, null));
        assertInvalidInput(() -> new ApprovalRequest(1L, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.APPROVED, T0, 0L, T1, null));
    }

    @Test
    @DisplayName("사유는 거절된 요청에만 둘 수 있다")
    void reasonOnlyForRejected()
    {
        assertInvalidInput(() -> new ApprovalRequest(1L, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.APPROVED, T0, APPROVER, T1, "reason"));
        assertInvalidInput(() -> new ApprovalRequest(1L, ApprovalType.STATUS_CHANGE, PLAYER, REQUESTER,
                PlayerStatus.LOCKED, null, ApprovalStatus.CANCELLED, T0, REQUESTER, T1, "reason"));
    }
}
