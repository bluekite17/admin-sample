package com.example.admin.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.SecurityConfig;
import com.example.admin.security.TokenStore;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 오류를 일부러 일으키는 임시 컨트롤러로 오류 응답의 모양을 확인한다.
 */
// 컨트롤러를 지정하지 않으면 실제 컨트롤러(PlayerController 등)까지 불러와 그 의존성이 필요해진다.
// 이 테스트는 임시 컨트롤러만 쓰도록 좁힌다.
@WebMvcTest(controllers = GlobalExceptionHandlerTest.FailingController.class)
@ActiveProfiles(GlobalExceptionHandlerTest.HANDLER_TEST_PROFILE)
@Import({GlobalExceptionHandler.class, SecurityConfig.class, GlobalExceptionHandlerTest.FailingController.class})
// 오류 응답 모양만 보는 테스트라 로그인한 사용자로 요청한다.
@WithMockUser
class GlobalExceptionHandlerTest
{
    static final String HANDLER_TEST_PROFILE = "handler-test";

    // SecurityConfig가 토큰 필터를 만들 때 필요한 빈들. 이 테스트에서는 쓰이지 않는다.
    @MockitoBean
    private TokenStore tokenStore;

    @MockitoBean
    private OperatorRepository operatorRepository;

    /**
     * 컴포넌트 스캔에 잡히는 컨트롤러라서, 전용 프로파일을 걸어 이 테스트에서만 켜지게 한다.
     * 그렇지 않으면 이후 다른 테스트나 실제 앱에 /test 경로가 섞인다.
     * (Spring 6부터는 @RequestMapping만으로는 컨트롤러로 인식되지 않는다.)
     */
    @RestController
    @Profile(HANDLER_TEST_PROFILE)
    @RequestMapping("/test")
    static class FailingController
    {
        @GetMapping("/invalid")
        String invalid()
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "닉네임은 비어 있을 수 없습니다.");
        }

        @GetMapping("/missing")
        String missing()
        {
            throw new DomainException(ErrorCode.NOT_FOUND, "플레이어를 찾을 수 없습니다. id=7");
        }

        @GetMapping("/unauthenticated")
        String unauthenticated()
        {
            throw new DomainException(ErrorCode.AUTHENTICATION_FAILED, "Invalid login id or password");
        }

        @GetMapping("/denied")
        String denied()
        {
            throw new DomainException(ErrorCode.ACCESS_DENIED, "Approval requires a supervisor");
        }

        @GetMapping("/conflict")
        String conflict()
        {
            throw new DomainException(ErrorCode.CONFLICT, "Approval request is already APPROVED");
        }

        @GetMapping("/stale")
        String stale()
        {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(
                    "com.example.admin.persistence.ApprovalRequestEntity", 7L);
        }

        @GetMapping("/boom")
        String boom()
        {
            throw new IllegalStateException("select * from operators where password_hash = 'secret'");
        }

        @GetMapping("/number/{value}")
        String number(@PathVariable long value)
        {
            return "ok";
        }

        @PostMapping("/body")
        String body(@RequestBody Map<String, String> body)
        {
            return "ok";
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("입력 규칙 위반은 400과 INVALID_INPUT으로 응답한다")
    void invalidInput() throws Exception
    {
        mockMvc.perform(get("/test/invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("닉네임은 비어 있을 수 없습니다."));
    }

    @Test
    @DisplayName("대상이 없으면 404와 NOT_FOUND로 응답한다")
    void notFound() throws Exception
    {
        mockMvc.perform(get("/test/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("플레이어를 찾을 수 없습니다. id=7"));
    }

    @Test
    @DisplayName("인증 실패는 401과 AUTHENTICATION_FAILED로 응답한다")
    void authenticationFailed() throws Exception
    {
        mockMvc.perform(get("/test/unauthenticated"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }

    @Test
    @DisplayName("권한이 없으면 403과 ACCESS_DENIED로 응답한다")
    void accessDenied() throws Exception
    {
        mockMvc.perform(get("/test/denied"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("현재 상태와 맞지 않는 요청은 409와 CONFLICT로 응답한다")
    void conflict() throws Exception
    {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.detail").value("Approval request is already APPROVED"));
    }

    @Test
    @DisplayName("다른 요청이 먼저 바꾼 데이터(낙관적 잠금 실패)는 409와 CONFLICT로 응답하고 내부 정보는 내보내지 않는다")
    void staleDataIsConflict() throws Exception
    {
        mockMvc.perform(get("/test/stale"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("ApprovalRequestEntity"))));
    }

    @Test
    @DisplayName("예상 못한 예외는 500으로 응답하고 내부 메시지는 내보내지 않는다")
    void unexpectedErrorIsHidden() throws Exception
    {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("서버 내부 오류가 발생했습니다."))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("select"))));
    }

    @Test
    @DisplayName("경로 값의 타입이 안 맞으면 400으로 응답한다")
    void typeMismatch() throws Exception
    {
        mockMvc.perform(get("/test/number/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("읽을 수 없는 JSON 본문은 400으로 응답한다")
    void malformedBody() throws Exception
    {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("없는 경로는 404로 응답한다")
    void unknownPath() throws Exception
    {
        mockMvc.perform(get("/test/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("허용하지 않는 메서드는 405로 응답한다")
    void wrongMethod() throws Exception
    {
        mockMvc.perform(post("/test/invalid"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }
}
