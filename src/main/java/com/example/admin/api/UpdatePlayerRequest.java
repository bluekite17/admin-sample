package com.example.admin.api;

/**
 * 플레이어 수정 요청. 이 API로 바꿀 수 있는 필드는 닉네임뿐이다.
 *
 * <p>잠금 상태(status)와 재화(gems)는 민감 필드라 일부러 요청 형식에 넣지 않는다. 필드가 없으니 이 API로는
 * 바꿀 방법이 없고, 그 필드를 바꾸는 흐름은 결재(5-1부)에서 따로 만든다.
 *
 * <p>정의되지 않은 필드가 오면 무시하지 않고 400으로 거부한다. 클라이언트가
 * {@code {"nickname":"a","gems":9999}}를 보냈을 때 gems가 조용히 버려지면, 바뀐 줄 아는 쪽과 실제 결과가
 * 어긋난다. 거부하면 "그 필드는 이 API에서 수정할 수 없다"는 것이 바로 드러난다.
 * Spring Boot의 기본 설정은 모르는 필드를 무시하므로, application.properties에서
 * {@code spring.jackson.deserialization.fail-on-unknown-properties=true}로 모든 요청 본문에 같은 규칙을 건다.
 * (클래스에 {@code @JsonIgnoreProperties(ignoreUnknown = false)}를 붙여도 전역 설정을 덮어쓰지 못한다.)
 */
public record UpdatePlayerRequest(String nickname)
{
}
