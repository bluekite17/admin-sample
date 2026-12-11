# Admin Sample

게임 서비스 운영 도구에서 공통으로 필요한 **권한, 변경 이력, 승인 흐름**을 가상의 도메인으로 구현한 Java / Spring Boot REST API 포트폴리오입니다.

## 한눈에 보기
- **무엇을:** 운영자 로그인, 레벨별 API 접근 제어, 플레이어 조회와 수정, 변경 이력, 민감 액션(계정 잠금, 재화 증감)의 승인 흐름
- **범위:** 어느 서비스에나 있는 보편적인 문제만 다룹니다. 특정 서비스의 구현은 일부러 담지 않았습니다.
- **스택:** Java 25, Spring Boot 4.0.0, Spring Data JPA, Spring Security, SQLite, JUnit

### 핵심 설계 판단
1. **권한은 "API 그룹 × 운영자 레벨" 표로 정합니다.** 표는 설정 파일에 있고, 잘못되면 서버가 시작하지 못합니다. 그룹에 연결되지 않은 경로는 기본적으로 거부합니다. → [4절](#4-권한-정책)
2. **변경과 이력은 한 트랜잭션입니다.** 이력 저장이 실패하면 플레이어 변경도 되돌려지고, 이를 롤백 테스트로 확인합니다. → [6절](#변경-이력은-같은-트랜잭션으로-저장)
3. **승인 규칙은 도메인 모델이 가집니다.** 한 번만 처리, 취소는 요청자만이라는 규칙이 Spring 없이 도는 순수 Java에 있어 단위 테스트로 검증됩니다. → [3절](#3-주요-컴포넌트)
4. **토큰은 서버 저장 방식이고 해시만 보관합니다.** 로그아웃과 재로그인 시 즉시 폐기되고, 마지막 사용 후 30분과 발급 후 8시간이라는 두 가지 만료를 둡니다. → [6절](#인증-방식과-만료-정책)

### 일부러 하지 않은 것
토큰 외부 저장소(Redis), 로그인 시도 제한, 운영자 관리 API, DB 마이그레이션 도구입니다. 이유와 확장 방향은 [6절](#6-설계-판단)과 [8절](#8-향후-개선-과제)에 적었습니다.

### 바로 해 보기
```powershell
.\scripts\run-dev.ps1   # dev 프로파일로 서버 실행 (샘플 계정 포함)
.\mvnw.cmd test         # 전체 테스트
```
요청 예시는 [http/api.http](http/api.http)에서 로그인부터 승인 흐름까지 순서대로 실행해 볼 수 있습니다. 자세한 실행 방법은 [9절](#9-실행-및-테스트-방법)을 참고하세요.

## 1. 프로젝트 개요 및 목적
- Java / Spring Boot 기반의 운영 도구 REST API 개인 포트폴리오 프로젝트입니다.
- 게임 서비스 운영 도구를 개발하며 경험한 운영자 권한 관리와 사용자 정보 관리 요구를 바탕으로, 가상의 도메인과 데이터로 새로 만들었습니다. 실제 회사의 코드, 데이터, 내부 화면이나 구조는 사용하지 않습니다.
- 권한, 변경 이력, 승인 흐름처럼 어느 운영 도구에나 있는 보편적인 문제만 다루고, 특정 서비스에 한정된 구현은 의도적으로 범위에서 뺐습니다. 그래서 대규모 트래픽이나 다중 서버 같은 운영 규모의 문제는 이 샘플의 대상이 아닙니다.
- REST API를 어떻게 설계하고, 운영 관리용 서버를 어떻게 구성하는지, 그리고 그 판단의 이유를 보여주는 것이 목적입니다.

### 현재 상태
다음 기능이 구현되어 있고 자동 테스트로 확인합니다.
- 운영자 로그인과 토큰 인증
- 운영자 레벨(`VIEWER`, `OPERATOR`, `SUPERVISOR`, 비활성화 `DISABLED`)별 API 그룹 접근 제어
- 플레이어 목록 검색(닉네임, 상태), 페이지 조회, 상세 조회
- 플레이어 닉네임 수정
- 플레이어 정보 변경 이력의 기록과 조회
- 민감 액션(플레이어 계정 잠금과 해제, 가상 재화 증감)의 승인 흐름: `OPERATOR`가 요청하고 `SUPERVISOR`가 승인 또는 거절하며, 요청자는 처리 전에 취소할 수 있습니다.

### 이 샘플의 성격
- 변경 이력과 승인 흐름은 운영 도구에서 흔한 요구를 바탕으로 이 샘플을 위해 새로 설계한 정책이며, 실제 서비스의 정책이나 구현과는 무관합니다.
- 샘플 데이터는 가상의 계정과 플레이어만 사용합니다.

## 2. 프로젝트 구조
```text
src/main/java/com/example/admin
├── api          컨트롤러, 요청과 응답 record, 공통 오류 처리(GlobalExceptionHandler)
├── service      업무 흐름과 트랜잭션 (플레이어, 변경 이력, 승인, 로그인)
├── domain
│   ├── model        운영자, 플레이어, 변경 이력 한 건, 승인 요청 (불변 record와 enum)
│   ├── permission   API 그룹과 레벨별 권한 정책
│   └── exception    DomainException, ErrorCode
├── persistence  JPA 엔티티, 저장소, 값 변환기, dev 시드 데이터
└── security     Bearer 토큰 인증 필터, 토큰 저장소, 그룹별 접근 판단, 401/403 응답
```
의존 방향은 `api -> service -> domain`, `service -> persistence`이고, 로그인한 운영자와 토큰은 `security`를 거칩니다. 도메인 모델은 Spring이나 JPA를 모르고, 입력 검증과 상태 전이 규칙을 스스로 갖습니다.

## 3. 주요 컴포넌트
- **도메인 모델:** `Operator`, `Player`, `AuditLogEntry`, `ApprovalRequest`는 불변 record이고 생성할 때 값을 검증합니다. 값을 바꿀 때는 바뀐 새 객체를 돌려줍니다. 승인 요청의 처리 규칙(대기 상태가 아닌 요청은 승인, 거절, 취소 불가, 취소는 요청자만)도 `ApprovalRequest`가 가집니다.
- **권한 정책:** `PermissionPolicy`가 설정에서 받은 레벨별 `ApiGroup` 표를 검증해 쥐고 있고, 레벨 변경 규칙은 코드로 가집니다. `SecurityConfig`가 경로를 그룹에 연결하고, `ApiGroupAuthorizationManager`가 요청마다 판단합니다.
- **인증:** `AuthService`가 로그인하고, `TokenStore`가 토큰을 발급하고 확인하며, `BearerTokenAuthenticationFilter`가 요청마다 토큰으로 운영자를 찾습니다.
- **서비스:** `PlayerService`(검색, 닉네임 수정), `AuditLogService`(플레이어별 이력 조회, 전체 이력 검색), `ApprovalService`(승인 요청의 생성, 조회, 승인, 거절, 취소)가 트랜잭션 경계입니다.
- **저장소:** Spring Data JPA와 SQLite입니다. 엔티티는 도메인 모델과 분리되어 있고 `from`과 `toDomain`으로 오갑니다. 승인 요청과 플레이어에는 낙관적 잠금(`@Version`)을 둬서, 읽은 뒤 다른 요청이 먼저 바꾼 행을 덮어쓰지 못하게 합니다. 변경은 읽어 온 엔티티에 `updateFrom`으로 반영해서 저장하므로 읽을 때의 버전이 함께 검사됩니다. DB 외래 키는 쓰지 않고 정합성을 코드에서 지키며, 조회와 정렬에 쓰는 컬럼에는 인덱스를 둡니다(6절 "외래 키를 쓰지 않는 이유와 인덱스").

## 4. 권한 정책
권한은 API를 그룹으로 묶고, 운영자 레벨마다 쓸 수 있는 그룹을 정하는 방식입니다. 레벨별로 쓸 수 있는 그룹은 `application.properties`의 `app.auth.permissions.levels.*`에서 정하고(바꾸면 서버를 다시 시작해야 합니다), 시작할 때 `PermissionPolicy`가 표를 검증합니다. 레벨이 빠졌거나 `DISABLED`에 그룹이 있거나 모르는 이름이 있으면 시작하지 못합니다. 경로와 그룹의 연결과 레벨 변경 규칙은 코드에 있고, 아래 표는 설정 파일의 기본값이며 테스트로 검증됩니다.

| API 그룹 | 대상 API | `VIEWER` | `OPERATOR` | `SUPERVISOR` |
| --- | --- | :---: | :---: | :---: |
| `PLAYER_READ` | 플레이어 목록 검색, 상세 조회 | O | O | O |
| `AUDIT_LOG_READ` | 플레이어 변경 이력 조회 | O | O | O |
| `PLAYER_UPDATE` | 플레이어 닉네임 수정 | | O | O |
| `APPROVAL_REQUEST` | 승인 요청 생성, 본인 요청 취소 | | O | O |
| `APPROVAL_READ` | 승인 요청 목록과 상세 조회 | | O | O |
| `APPROVAL_DECIDE` | 승인 요청 승인, 거절 | | | O |

- `DISABLED`는 로그인할 수 없고, 어떤 그룹도 쓸 수 없습니다.
- 로그인(`POST /api/auth/login`)은 인증 없이 호출할 수 있고, 로그아웃과 `GET /api/me`는 로그인한 누구나 호출할 수 있습니다. 그 밖의 `/api/**`는 그룹에 연결된 경로만 열려 있고, 연결되지 않은 경로와 메서드는 기본적으로 거부합니다(default deny).
- 승인 규칙: `SUPERVISOR`는 자신이 요청한 건도 승인하거나 거절할 수 있고(자기전결), 취소는 요청한 본인만 할 수 있습니다(403). `SUPERVISOR`도 다른 사람의 요청을 취소할 수 없습니다.
- 운영자 레벨은 시드 데이터로만 정하고 변경하는 API는 없습니다. 레벨 변경 규칙은 `PermissionPolicy.canChangeLevel`에 규칙으로만 있고 테스트로 보여 줍니다. 자세한 이유는 6절을 참고하세요.

## 5. API 명세
요청과 응답은 JSON이고, 시각은 UTC ISO-8601 형식입니다. 로그인을 뺀 모든 API는 `Authorization: Bearer <accessToken>` 헤더가 필요합니다. 요청 형식은 [http/api.http](http/api.http)에 그대로 실행해 볼 수 있는 예시로 있습니다.

| 메서드 | 경로 | API 그룹 | 설명 |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | 없음 (토큰 불필요) | 로그인, 토큰 발급 |
| POST | `/api/auth/logout` | 없음 (로그인만 필요) | 로그아웃, 쓴 토큰을 바로 폐기 |
| GET | `/api/me` | 없음 (로그인만 필요) | 내 로그인 ID, 레벨, 쓸 수 있는 그룹 |
| GET | `/api/players` | `PLAYER_READ` | 플레이어 검색 (`nickname`, `status`, `page`, `size`) |
| GET | `/api/players/{playerId}` | `PLAYER_READ` | 플레이어 상세 |
| PUT | `/api/players/{playerId}` | `PLAYER_UPDATE` | 닉네임 수정 |
| GET | `/api/players/{playerId}/audit-logs` | `AUDIT_LOG_READ` | 변경 이력 (`page`, `size`) |
| GET | `/api/audit-logs` | `AUDIT_LOG_READ` | 전체 변경 이력 검색 (`operatorId`, `targetPlayerId`, `field`, `from`, `to`, `page`, `size`) |
| POST | `/api/approvals` | `APPROVAL_REQUEST` | 승인 요청 생성 |
| GET | `/api/approvals` | `APPROVAL_READ` | 승인 요청 목록 (`status`, `page`, `size`) |
| GET | `/api/approvals/{approvalId}` | `APPROVAL_READ` | 승인 요청 상세 |
| POST | `/api/approvals/{approvalId}/approve` | `APPROVAL_DECIDE` | 승인하고 변경을 적용 |
| POST | `/api/approvals/{approvalId}/reject` | `APPROVAL_DECIDE` | 거절 (사유는 선택) |
| POST | `/api/approvals/{approvalId}/cancel` | `APPROVAL_REQUEST` | 요청자 본인이 취소 |

### 로그인
```http
POST /api/auth/login
Content-Type: application/json

{ "loginId": "operator01", "password": "sample-password" }
```
```json
{ "accessToken": "k3J...", "tokenType": "Bearer", "expiresAt": "2026-12-01T09:30:00Z" }
```
토큰을 쓸 때마다 `expiresAt`이 연장됩니다. 운영자당 유효한 토큰은 하나라서, 같은 운영자가 다시 로그인하면 이전 토큰은 폐기됩니다. 로그아웃(`POST /api/auth/logout`)은 요청에 쓴 토큰을 폐기하고 204로 응답합니다. 로그인 실패는 이유(없는 계정, 틀린 암호, 비활성 계정)와 상관없이 똑같은 401로 응답합니다.

### 내 정보
```http
GET /api/me
Authorization: Bearer <accessToken>
```
```json
{
  "loginId": "operator01",
  "level": "OPERATOR",
  "apiGroups": ["PLAYER_READ", "PLAYER_UPDATE", "AUDIT_LOG_READ", "APPROVAL_REQUEST", "APPROVAL_READ"]
}
```
로그인한 본인의 로그인 ID와 레벨, 쓸 수 있는 API 그룹만 돌려줍니다. 암호 해시나 다른 운영자 정보, 레벨별 전체 권한표는 담지 않습니다. 화면에서 메뉴를 보여 줄지 정하는 데 쓸 수 있습니다.

### 플레이어 검색
```http
GET /api/players?nickname=fox&status=ACTIVE&page=0&size=20
Authorization: Bearer <accessToken>
```
```json
{
  "items": [
    { "id": 3, "nickname": "SilentFox", "status": "ACTIVE", "gems": 0,
      "createdAt": "2026-10-03T00:00:00Z", "updatedAt": "2026-10-03T00:00:00Z" }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```
- 모든 조건은 선택입니다. 닉네임은 부분 일치입니다.
- 결과가 없어도 오류가 아니라 빈 목록과 함께 200입니다. `size`는 1 이상 100 이하(기본 20)이고, 벗어나면 400입니다.

### 닉네임 수정
```http
PUT /api/players/3
Authorization: Bearer <accessToken>
Content-Type: application/json

{ "nickname": "SilentWolf" }
```
수정된 플레이어를 200으로 돌려줍니다. `nickname` 외의 필드(`status`, `gems` 등)를 보내면 400으로 거부합니다. 잠금 상태와 재화는 이 API로 바꿀 수 없고 승인 흐름으로만 바뀝니다. 수정한 운영자는 본문이 아니라 토큰에서 확인해 변경 이력에 기록하므로 다른 사람 이름으로 수정할 수 없습니다.

### 승인 요청 생성
```http
POST /api/approvals
Authorization: Bearer <accessToken>
Content-Type: application/json

{ "type": "GEMS_ADJUST", "targetPlayerId": 7, "gemsDelta": -200 }
```
```json
{
  "id": 1, "type": "GEMS_ADJUST", "targetPlayerId": 7,
  "newStatus": null, "gemsDelta": -200, "status": "PENDING",
  "requestedBy": 3, "requestedByLoginId": "operator01", "requestedAt": "2026-12-01T09:00:00.123Z",
  "decidedBy": null, "decidedByLoginId": null, "decidedAt": null, "reason": null
}
```
201과 함께 `Location: /api/approvals/1`을 돌려줍니다.
- `type`은 `STATUS_CHANGE`(`newStatus`: `ACTIVE` 또는 `LOCKED`)와 `GEMS_ADJUST`(`gemsDelta`: 0이 아닌 정수) 두 가지이며, 각각 해당 필드만 보냅니다.
- 요청할 때 의미가 있는지 확인합니다. 이미 그 상태이면 409이고, 재화가 음수가 되면 400입니다.
- 같은 내용의 PENDING 요청을 여러 건 만들 수 있고, 만료는 없습니다(이 샘플의 정책).
- 요청 상태는 `PENDING`(대기), `APPROVED`(승인), `REJECTED`(거절), `CANCELLED`(취소)입니다. 만들어진 요청은 `PENDING`이고, 승인, 거절, 취소 중 하나로 한 번만 바뀝니다. `PENDING`이 아닌 요청에 승인, 거절, 취소를 다시 요청하면 409입니다.

### 승인 요청 조회
```http
GET /api/approvals?status=APPROVED&page=0&size=20
Authorization: Bearer <accessToken>
```
```json
{
  "items": [
    {
      "id": 1, "type": "GEMS_ADJUST", "targetPlayerId": 7,
      "newStatus": null, "gemsDelta": -200, "status": "APPROVED",
      "requestedBy": 3, "requestedByLoginId": "operator01", "requestedAt": "2026-12-01T09:00:00.123Z",
      "decidedBy": 4, "decidedByLoginId": "supervisor01", "decidedAt": "2026-12-01T09:10:00.456Z", "reason": null
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```
- 상세 조회(`GET /api/approvals/{approvalId}`)는 위 `items`의 한 건과 같은 모양을 돌려주고, 없는 요청은 404입니다.
- `status`는 선택이고, 주면 그 상태의 요청만 나옵니다(`PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`). 모르는 값은 400입니다.
- 최근에 요청한 것이 먼저 나옵니다. 요청한 사람과 상관없이 모든 요청이 보입니다(`APPROVAL_READ`).
- 결과가 없어도 빈 목록과 200입니다. 거절된 요청은 `reason`에 사유가 들어가고, 아직 처리되지 않았으면 `decidedBy`, `decidedAt`, `reason`이 null입니다.

### 승인, 거절, 취소
```http
POST /api/approvals/1/approve
Authorization: Bearer <accessToken>
```
- 승인하면 플레이어에 변경을 적용하고 변경 이력을 남기며, 요청은 `APPROVED`가 됩니다. 이 세 가지는 한 트랜잭션입니다.
- 승인할 때 플레이어가 이미 그 상태이거나 재화가 모자라면 409이고, 요청은 `PENDING`으로 남습니다(요청자가 취소하거나 승인자가 거절해 정리합니다).
- 거절은 본문 `{ "reason": "..." }`로 사유를 줄 수 있습니다(선택, 200자 이하). 본문이 없어도 됩니다. 거절과 취소는 플레이어와 변경 이력을 건드리지 않습니다.
- 두 사람이 같은 요청을 동시에 처리하면 먼저 끝낸 쪽만 반영되고 나머지는 409입니다.
- 같은 플레이어를 다른 요청(다른 승인, 닉네임 수정)이 먼저 바꿨을 때도 마찬가지입니다. 늦게 끝난 쪽은 409이고 요청은 `PENDING`으로 남으며, 먼저 반영된 변경은 덮어쓰이지 않습니다. 다시 조회해서 처리하면 됩니다.

### 변경 이력 조회
```http
GET /api/players/7/audit-logs?page=0&size=20
Authorization: Bearer <accessToken>
```
```json
{
  "items": [
    { "targetPlayerId": 7, "operatorId": 3, "operatorLoginId": "operator01",
      "approvedBy": 4, "approvedByLoginId": "supervisor01",
      "field": "gems", "beforeValue": "560", "afterValue": "360", "changedAt": "2026-12-01T09:00:00.123Z" }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```
- 최근 변경이 먼저 나옵니다. 승인을 거친 변경(`status`, `gems`)은 `operatorId`가 요청자이고 `approvedBy`가 승인자입니다. 바로 수정하는 닉네임 변경은 `approvedBy`가 null입니다.
- 이력이 없으면 빈 목록과 200이고, 없는 플레이어는 404입니다.

### 전체 변경 이력 검색
플레이어를 가리지 않고 이력 전체에서 조건으로 찾습니다. "이 운영자가 오늘 한 변경"처럼 감사에서 자주 쓰는 조회입니다. 응답 형식은 위 변경 이력 조회와 같습니다.
```http
GET /api/audit-logs?operatorId=3&field=gems&from=2026-12-01T00:00:00Z&to=2026-12-02T00:00:00Z&page=0&size=20
```
- 조건은 모두 선택이고 함께 주면 모두 맞는 이력만 나옵니다. `operatorId`는 변경한 운영자(요청자)이고 승인자로는 찾지 않습니다. `field`는 `nickname`, `status`, `gems` 같은 변경 항목입니다.
- 시각은 UTC ISO-8601이고 `from` 이상, `to` 미만입니다. 이어 붙인 기간이 겹치거나 빠지지 않습니다. 최근 변경이 먼저 나옵니다.
- 맞는 이력이 없으면 404가 아니라 빈 목록과 200입니다. 조건은 거르는 값이라, 없는 운영자나 플레이어도 오류가 아닙니다. 번호가 1보다 작거나, 시각 형식이 틀리거나, `from`이 `to`보다 늦거나, 페이지 입력이 범위를 벗어나면 400입니다.

### 오류 응답 형식
모든 오류는 RFC 9457 `application/problem+json` 형식이고, 이 프로젝트가 정한 `code` 필드가 붙습니다.
```json
{ "type": "about:blank", "title": "Forbidden", "status": 403, "detail": "Access denied",
  "code": "ACCESS_DENIED", "requiredGroup": "APPROVAL_DECIDE",
  "requestId": "3f9c1d2e-8a4b-4c57-9e0a-6b1d2f7a5c90" }
```
`requestId`는 그 요청을 서버 로그에서 찾는 번호입니다. 오류가 나면 이 값을 알려 주면 운영자가 같은 번호가 찍힌 로그에서 원인을 찾을 수 있습니다. 같은 값이 모든 응답(성공 포함)의 `X-Request-Id` 헤더에도 있습니다.

| 상태 | `code` | 언제 |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | 필수 값 누락, 형식 오류, 모르는 필드, 범위를 벗어난 값, 깨진 JSON |
| 401 | `AUTHENTICATION_FAILED` | 로그인 실패, 토큰이 없거나 만료됨 |
| 403 | `ACCESS_DENIED` | 그 API 그룹을 쓸 수 없음 (`requiredGroup`으로 필요한 그룹만 알림), 남의 요청 취소, 그룹에 연결되지 않은 `/api` 경로나 메서드 (`requiredGroup` 없음) |
| 404 | `NOT_FOUND` | 없는 플레이어, 없는 승인 요청 |
| 405 | `METHOD_NOT_ALLOWED` | 허용되지 않는 메서드(로그인 경로에서만 나옴. 나머지 `/api` 경로는 아래 설명대로 403) |
| 406 | `NOT_ACCEPTABLE` | `Accept`에 JSON이 없음(예: `application/xml`만 요청) |
| 409 | `CONFLICT` | 이미 처리된 요청, 적용할 수 없는 변경, 동시 수정 |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | 본문의 `Content-Type`이 JSON이 아님(예: `text/plain`) |
| 500 | `INTERNAL_ERROR` | 예상하지 못한 오류. 내용은 응답에 싣지 않고 서버 로그에만 남김 |

403 응답은 필요한 그룹 이름만 알리고, 어떤 레벨이 그 그룹을 쓸 수 있는지 같은 정책의 내부 구조는 알리지 않습니다.

위 표의 405, 406, 415는 Spring MVC가 만드는 오류에 같은 모양과 `code`를 붙인 것입니다. 로그인 경로를 뺀 `/api/**`는 그룹에 연결되지 않은 메서드를 405가 아니라 403으로 막으므로(기본 거부), 예를 들어 `DELETE /api/players/1`은 405가 아니라 403입니다. 인증이 없으면 401입니다.

### API별 응답 상태
모든 `/api/**`(로그인 제외)는 공통으로 토큰이 없거나 만료되면 401, 그룹을 쓸 수 없으면 403, 예상하지 못한 오류는 500입니다. 아래는 그 밖에 API마다 나올 수 있는 상태입니다.

| API | 성공 | 그 밖의 오류 |
| --- | --- | --- |
| `POST /api/auth/login` | 200 | 400(필드 누락, 깨진 JSON), 401(실패 이유는 구별하지 않음) |
| `POST /api/auth/logout` | 204 | |
| `GET /api/me` | 200 | |
| `GET /api/players` | 200 | 400(`page`, `size`, `status` 값) |
| `GET /api/players/{playerId}` | 200 | 400(번호가 숫자가 아니거나 1 미만), 404 |
| `PUT /api/players/{playerId}` | 200 | 400(닉네임 규칙, 모르는 필드, 번호), 404, 409(동시 수정) |
| `GET /api/players/{playerId}/audit-logs` | 200 | 400, 404(없는 플레이어) |
| `GET /api/audit-logs` | 200 | 400(번호, 시각, 기간, 페이지 범위). 없는 운영자나 플레이어는 오류가 아니라 빈 목록 |
| `POST /api/approvals` | 201 | 400(종류와 값이 안 맞음, 재화가 음수가 됨), 404(없는 플레이어), 409(이미 그 상태) |
| `GET /api/approvals` | 200 | 400(`status`, 페이지) |
| `GET /api/approvals/{approvalId}` | 200 | 400, 404 |
| `POST /api/approvals/{approvalId}/approve` | 200 | 400, 404(요청 또는 플레이어 없음), 409(이미 처리됨, 적용할 수 없는 상태, 동시 수정) |
| `POST /api/approvals/{approvalId}/reject` | 200 | 400(번호, 사유 길이), 404, 409 |
| `POST /api/approvals/{approvalId}/cancel` | 200 | 400, 403(요청한 본인이 아님), 404, 409 |

같은 요청이 여러 문제를 가질 때는 번호 형식(400), 대상 존재(404), 상태(409), 값 규칙(400) 순서로 먼저 걸리는 오류를 돌려줍니다. 취소는 남의 요청이 끝났는지 알려 주지 않도록 본인 확인(403)을 상태 확인(409)보다 먼저 합니다.

### 같은 요청을 다시 보낼 때
네트워크가 끊겨 응답을 못 받으면 클라이언트는 같은 요청을 다시 보내게 됩니다. API마다 다시 보냈을 때의 결과가 아래처럼 정해져 있습니다.

| API | 다시 보내면 |
| --- | --- |
| 조회(`GET`) | 읽기만 하므로 몇 번 보내도 같습니다. |
| 닉네임 수정(`PUT`) | 같은 값이면 200이고 아무것도 쓰지 않습니다. 변경 이력이 늘지 않고 수정 시각도 그대로입니다. 목표 상태(닉네임)를 보내는 방식이라 재시도해도 안전합니다. |
| 승인, 거절, 취소 | 상태가 한 번만 바뀌므로 두 번째는 409이고 변경은 중복 적용되지 않습니다. 재시도에서 409를 받았다면 상세 조회로 요청의 상태를 확인하고, 원하던 처리가 이미 끝났다면 성공으로 보면 됩니다. |
| 승인 요청 생성(`POST /api/approvals`) | **멱등하지 않습니다.** 같은 내용으로 다시 보내면 PENDING 요청이 한 건 더 생깁니다(이 샘플의 정책). |
| 로그아웃 | 이미 폐기된 토큰이라 두 번째는 401입니다. |
| 로그인 | 매번 새 토큰을 발급하고 같은 운영자의 이전 토큰은 폐기됩니다. |

같은 요청을 동시에 두 번 처리하면(승인끼리, 승인과 취소 등) 낙관적 잠금으로 먼저 끝낸 쪽만 반영되고 나머지는 409입니다.

승인 요청 생성에 멱등 키(`Idempotency-Key` 헤더)를 두지 않은 것은 일부러입니다. 중복으로 생긴 요청은 승인 전에는 플레이어를 바꾸지 않고, 승인자가 목록에서 보고 거절하거나 요청자가 취소할 수 있어 피해가 작습니다. 재시도하기 전에 `GET /api/approvals?status=PENDING`으로 이미 만들어졌는지 확인할 수 있습니다. 재화 지급처럼 중복이 바로 손해가 되는 API라면 키를 받아 일정 기간 같은 응답을 돌려주는 방식이 필요하고, 이는 [8절](#8-향후-개선-과제)에 적었습니다.

## 6. 설계 판단

### 인증 방식과 만료 정책
- 로그인하면 임의의 32바이트 토큰을 발급하고 `Authorization: Bearer` 헤더로 받습니다. 서버는 토큰 원본이 아니라 SHA-256 해시만 메모리에 저장합니다. 토큰은 이미 예측할 수 없는 값이라 암호처럼 느린 해시(BCrypt)는 필요 없고, 요청마다 쓰이므로 빠른 해시를 골랐습니다. 운영자 암호는 BCrypt 해시로만 저장합니다.
- 만료는 두 가지입니다. 마지막으로 쓴 뒤 30분이 지나면 만료되고(쓸 때마다 연장), 발급 후 8시간이 지나면 계속 쓰고 있어도 만료됩니다. `application.properties`의 `app.auth.token.idle-timeout`, `app.auth.token.max-lifetime`으로 바꿀 수 있습니다.
- 운영자당 유효한 토큰은 하나입니다. 같은 운영자가 다시 로그인하면 이전 토큰은 폐기되므로, 한 운영자가 여러 기기에서 동시에 로그인할 수 없습니다.
- 권한은 요청마다 확인합니다. 요청마다 운영자를 다시 읽으므로, 로그인 뒤에 운영자가 `DISABLED`가 되면 가진 토큰도 바로 쓸 수 없습니다.

### 이 방식의 한계
- 토큰 저장소가 서버 메모리라서 서버를 다시 시작하면 모든 토큰이 사라지고 다시 로그인해야 합니다. 서버를 여러 대로 늘리면 서로의 토큰을 알지 못합니다. 한 대로 도는 샘플에는 충분하다고 보았습니다.
- 로그인 시도 횟수를 제한하지 않습니다(무차별 대입 방어 없음).
- 암호 변경 기능이 없습니다.

### 변경 이력은 같은 트랜잭션으로 저장
플레이어를 바꾸는 쪽(닉네임 수정, 승인)은 플레이어 저장과 이력 저장을 한 트랜잭션으로 묶습니다. 이력 저장이 실패하면 플레이어 변경도 되돌려지므로, 이력 없이 바뀐 플레이어나 반영되지 않았는데 남은 이력이 생기지 않습니다. 롤백은 이력 저장을 일부러 실패시키는 테스트로 확인합니다.

### 승인 흐름
- 잠금 상태와 재화는 닉네임과 달리 바로 수정할 수 없고 승인 요청을 거쳐야 합니다. 요청, 거절, 취소는 변경 이력에 남기지 않고 승인되어 실제로 값이 바뀔 때만 남깁니다. 승인 요청 자체가 처리 내역(요청자, 처리자, 처리 시각, 사유)을 가집니다.
- 요청한 뒤 플레이어가 바뀌었을 수 있어서 승인할 때 다시 확인합니다.
- 요청과 승인의 분리는 레벨로 합니다. 승인 권한이 없는 `OPERATOR`는 요청만 할 수 있고, 승인 권한이 있는 `SUPERVISOR`는 자기 요청도 승인할 수 있습니다(자기전결). 이때 변경 이력에는 요청자와 승인자가 같은 운영자로 남아, 감사할 때 누가 스스로 처리했는지 이력으로 확인할 수 있습니다. 이 샘플은 `SUPERVISOR`가 한 명이라는 전제여서 자기전결로 둡니다. `SUPERVISOR`가 두 명 이상이 되면 자기 요청은 다른 `SUPERVISOR`가 승인하는 상호 승인으로 확장할 수 있습니다.

### 플레이어 삭제 API를 만들지 않은 이유
이 샘플은 플레이어를 지우는 API를 범위에 넣지 않았습니다. 변경 이력과 승인 요청이 플레이어를 가리키므로, 지우면 그 기록의 대상이 사라집니다. 필요하다면 삭제 대신 잠금 상태(`LOCKED`)로 다루는 것이 이 샘플의 방식입니다. 관리 데이터(이력, 승인 요청)와 플레이어는 DB 외래 키로 묶지 않으므로(아래 "외래 키를 쓰지 않는 이유와 인덱스"), 이 규칙은 DB가 아니라 API 범위로 지킵니다.

### 외래 키를 쓰지 않는 이유와 인덱스
- **DB 외래 키(FK)는 쓰지 않고 정합성을 코드에서 지킵니다.** 변경 이력과 승인 요청은 운영자와 플레이어를 번호로만 가리킵니다. 게임 서비스에서 흔한 방식으로, 이유는 세 가지입니다. 첫째, 쓰기마다 부모 행을 확인하고(MySQL InnoDB는 부모 행에 공유 잠금도 겁니다) 같은 플레이어나 운영자를 가리키는 쓰기가 몰리면 잠금 경합이 생길 수 있습니다. 둘째, 플레이어 같은 고객 데이터를 샤드로 나누거나 다른 저장소로 옮기면 DB 수준의 FK를 걸 수 없습니다. 셋째, 대용량 테이블의 온라인 스키마 변경, 대량 적재와 이관, 삭제 순서 제약이 번거로워집니다.
- **대신 코드가 지킵니다.** 운영자 번호는 요청 본문이 아니라 인증된 토큰에서 오고, 인증 필터가 요청마다 운영자를 DB에서 읽어 확인하므로 없는 운영자를 가리키는 기록은 구조상 만들어지지 않습니다. 플레이어는 서비스가 있는지 확인하고(없으면 404) 승인할 때 한 번 더 확인합니다. 조회할 때 가리키는 운영자가 없으면 로그인 ID만 비워 두고 기록은 그대로 보여 줍니다. 유일성(`operators.login_id`)과 낙관적 잠금(`@Version`)은 코드로 경합 없이 지키기 어려워 DB 제약으로 남겼습니다. `SchemaTest`가 FK가 없다는 것과 가리키는 행이 없어도 기록이 저장된다는 것을 확인합니다.
- **한계:** 이 샘플은 SQLite 단일 파일이라 FK가 성능에 주는 영향을 실제로 재서 보여 줄 수는 없습니다. 업계 관행과 그 이유를 설명하는 것입니다. 또 코드 버그나 DB 직접 수정으로 생긴 고아 행을 찾는 점검 배치(쿼리)는 이 샘플에 없습니다.
- **인덱스:** 변경 이력은 `(target_player_id, changed_at)`, `(operator_id, changed_at)`, `(changed_at)`, 승인 요청은 `(status, requested_at)`입니다. 각각 "한 플레이어의 이력을 최근 순으로", "한 운영자의 이력을 최근 순으로", "기간만 주고 최근 순으로", "상태로 거르고 최근 순으로" 읽는 조회와 정렬에 맞췄습니다. 전체 이력 검색에서 변경 항목(`field`)이나 플레이어로 거르는 조건은 앞의 인덱스로 범위를 좁힌 뒤 확인하므로 따로 인덱스를 두지 않았습니다. 닉네임 검색은 앞쪽 와일드카드(`%닉네임%`)라서 인덱스를 쓸 수 없고, 데이터가 많아지면 별도의 검색 방식이 필요합니다.

### 운영자 레벨 변경 API를 만들지 않은 이유
- 이 샘플에는 운영자를 만들거나 레벨을 바꾸는 API가 없고, 레벨은 시드 데이터로만 정합니다. `SUPERVISOR` 지정은 시스템(API) 밖에서만 하는 것으로 두었습니다.
- 레벨 변경 규칙은 `PermissionPolicy`에 있습니다. 새 레벨은 자기 레벨보다 아래만 줄 수 있고(`OPERATOR`는 `VIEWER`와 `DISABLED`, `SUPERVISOR`는 `OPERATOR`, `VIEWER`, `DISABLED`), 대상은 자기 레벨 이하여야 합니다. 이 규칙은 단위 테스트로 확인합니다.
- 상용 서비스라면 레벨 변경을 민감 액션으로 보고 승인 흐름에 포함하는 확장을 고려할 수 있습니다.

### 서버 로그
- 거부된 요청을 운영하는 쪽이 알 수 있도록 로그에 남깁니다. 권한 거부는 운영자 ID, 메서드, 경로, 필요한 그룹을, 로그인 실패는 실패 종류를 남기고, 둘 다 클라이언트 주소(연결된 실제 주소)를 함께 남깁니다. `X-Forwarded-For` 같은 헤더는 클라이언트가 마음대로 보낼 수 있어 읽지 않습니다.
- 요청마다 서버가 요청 ID(UUID)를 만들어 로그 줄마다 붙이고(`logging.pattern.level`), 응답 헤더 `X-Request-Id`와 오류 응답의 `requestId`에도 같은 값을 싣습니다. 클라이언트가 보낸 `X-Request-Id`는 받지 않고 서버가 새로 만듭니다. 받으려면 길이와 문자를 검사해야 하고, 그래도 다른 요청의 번호를 흉내 내거나 로그를 헷갈리게 하는 데 쓰일 수 있기 때문입니다. 필터를 보안 필터보다 앞에 둬서 401, 403처럼 보안 단계에서 끝나는 응답에도 붙고, 요청이 끝나면 로그에 쓰는 값(MDC)을 지웁니다.
- 토큰, 암호, 쿼리 문자열, 요청 본문, 입력한 로그인 ID는 로그에 남기지 않습니다(값에 줄바꿈을 섞어 로그를 위조하거나 개인 정보가 남는 것을 막기 위해서입니다).
- 클라이언트 주소는 개인 정보일 수 있습니다. 이 샘플은 로그를 파일로 보관하거나 지우는 정책을 두지 않았고(콘솔 출력만), 상용이라면 보관 기간과 삭제 기준을 정해야 합니다.

## 7. 테스트 전략
테스트는 Spring 없이 도는 것부터 실제 연결까지 Layer별로 나눕니다. Layer마다 확인하는 대상이 다르고, 같은 규칙은 가능한 한 단순한 테스트에서 확인하고, 연결이 필요한 테스트에서는 연결만 봅니다.

| Layer | 방식 | 확인하는 것 |
| --- | --- | --- |
| 도메인 | 순수 JUnit (Spring 없음) | 입력 검증, 승인 요청의 상태 전이와 처리 규칙, 권한 정책의 표와 레벨 변경 규칙 |
| 저장소 | `@DataJpaTest` (SQLite 파일 DB) | 엔티티와 도메인의 왕복, 코드 값 변환, 낙관적 잠금, 테이블 생성 형태(`SchemaTest`: 외래 키가 없음, 인덱스, 가리키는 행이 없어도 기록이 저장됨) |
| 서비스 | `@DataJpaTest` + 서비스 | 검색과 페이징, 변경 이력 기록, 승인 시 변경 적용, 롤백, 다른 요청이 먼저 바꾼 플레이어를 덮어쓰지 않는지 |
| 컨트롤러 | `@WebMvcTest` + 서비스 가짜 | 요청과 응답 모양, 상태 코드, 오류 응답 형식, 그룹별 접근 |
| 통합 | `@SpringBootTest` + MockMvc | 로그인으로 받은 실제 토큰으로 컨트롤러부터 SQLite까지 전체 연결 |

### 주요 검증 기준
- **권한별 접근:** 레벨(`VIEWER`, `OPERATOR`, `SUPERVISOR`, `DISABLED`)과 API 그룹의 모든 조합을 표로 확인하고(`ApiGroupAccessIntegrationTest`, `ApprovalFlowIntegrationTest`), 그룹에 연결되지 않은 경로와 메서드가 거부되는지, 경로 끝에 `/`를 붙여도 규칙을 피할 수 없는지 확인합니다. 로그인하지 않은 요청은 401, 로그인했지만 권한이 없으면 403으로 구분합니다.
- **인증과 토큰:** 만료(마지막 사용 후 30분, 발급 후 8시간), 로그아웃, 다시 로그인하면 이전 토큰이 폐기되는 것, 서버에 해시만 저장되는 것을 확인합니다. 시간은 시계를 직접 움직여 기다리지 않고 확인합니다.
- **롤백:** 변경 이력 저장을 일부러 실패시켜, 플레이어 변경이나 승인 요청 상태 변경이 함께 되돌려지는지 확인합니다(`PlayerUpdateRollbackTest`, `ApprovalApproveRollbackTest`).
- **검색과 페이징:** 조건 조합, 부분 일치, 빈 결과, 범위를 벗어난 페이지, 같은 시각 데이터의 정렬 고정을 확인합니다. 페이지를 넘길 때 겹치거나 빠지는 항목이 없어야 합니다.
- **승인 흐름:** 상태 전이(대기에서 승인, 거절, 취소로 한 번만), `SUPERVISOR`의 자기전결, 취소는 요청자만, 요청한 뒤 플레이어가 바뀐 경우의 처리, 요청부터 승인과 이력 조회까지의 전체 흐름을 확인합니다.
- **오류와 로그:** 모든 오류가 같은 모양(`code` 포함)으로 나오는지, 서버 내부 정보가 응답에 새지 않는지, 거부된 요청의 로그에 토큰과 요청 본문이 남지 않는지 확인합니다.
- **설정:** 권한 표 설정이 문서의 표와 같은지, 설정이 잘못되면 서버가 시작하지 못하는지 확인합니다.

### 테스트하지 않는 것
- 실제 HTTP 연결은 자동 테스트에서 쓰지 않습니다(MockMvc). 서버를 띄운 실제 확인은 `http/api.http`로 손으로 합니다.
- 동시 요청은 낙관적 잠금이 동작하는지를 확인할 뿐, 실제로 스레드를 동시에 돌리는 테스트는 없습니다. 같은 상황을 항상 똑같이 만들려고, 서비스가 읽은 플레이어를 "읽은 뒤에 다른 요청이 바꾼 낡은 상태"로 바꿔치기해 확인합니다(`PlayerConcurrentUpdateTest`). SQLite는 쓰기를 직렬화하므로 실제 동시 호출은 낙관적 잠금 예외가 아니라 DB 잠금 오류로 나타날 수 있습니다.
- 성능과 부하는 다루지 않습니다.

## 8. 향후 개선 과제
지금 구조에서 실제로 남아 있는 항목입니다.
- **토큰 저장소 외부화:** 토큰이 서버 메모리에 있어 재시작하면 모두 사라지고 서버를 여러 대로 늘릴 수 없습니다. 공유 저장소(예: Redis)로 옮기는 것을 생각할 수 있습니다.
- **로그인 보호:** 로그인 시도 횟수 제한이 없고 암호 변경 기능이 없습니다.
- **운영자 관리:** 운영자를 만들거나 레벨을 바꾸는 API가 없습니다. 추가한다면 레벨 변경을 승인 흐름에 포함하는 확장을 함께 고려할 수 있습니다.
- **로그 보관:** 로그를 콘솔에만 내보냅니다. 파일이나 중앙 저장소로 보내고, 클라이언트 주소 등의 보관 기간과 삭제 기준을 정해야 합니다.
- **멱등 키:** 승인 요청 생성은 같은 요청을 다시 보내면 중복으로 만들어집니다. `Idempotency-Key` 헤더로 같은 키의 재시도에 첫 응답을 돌려주는 방식을 추가할 수 있습니다. 키와 응답을 일정 기간 저장해야 하고 같은 키에 다른 본문이 오면 거부하는 규칙이 필요해서 지금은 두지 않았습니다.
- **정합성 점검:** DB 외래 키 없이 코드로 지키므로, 코드 버그나 DB 직접 수정으로 생긴 고아 행(없는 운영자나 플레이어를 가리키는 이력, 요청)을 주기적으로 찾는 점검 쿼리나 배치가 필요합니다.
- **스키마 관리:** 마이그레이션 도구 없이 `ddl-auto=update`로 테이블을 만들고 SQLite 파일 DB를 씁니다. 서버 DB와 마이그레이션 도구(예: Flyway)로 바꾸면 스키마 변경 이력을 관리할 수 있습니다.
- **API 문서 자동화:** API 명세를 이 문서와 `http/api.http`에 수동으로 반영합니다. OpenAPI 문서를 자동으로 만드는 도구를 쓰면 코드와 문서가 어긋나는 일을 줄일 수 있습니다.
- **변이 테스트:** 테스트가 규칙을 실제로 잡는지(구현을 망가뜨리면 실패하는지)를 자동으로 확인하지 않습니다. 변이 테스트 도구(예: PIT)를 도입하면 이를 자동화할 수 있습니다.

## 9. 실행 및 테스트 방법

### 기술 구성
- Java 25 (LTS)
- Spring Boot 4.0.0
- SQLite (파일 DB)
- Maven Wrapper (Maven 3.9.12)

### 실행
JDK 25가 필요하며, Maven Wrapper를 처음 실행할 때는 인터넷 연결이 필요합니다. 프로젝트 루트에서 실행합니다.

```powershell
$env:JAVA_HOME = 'C:\Java\jdk-25' # JDK 설치 경로에 맞게 변경
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\scripts\run-dev.ps1
```

`java -version`이 25로 나오면 환경 변수 설정은 생략해도 됩니다. `run-dev.ps1`은 개발(`dev`) 프로파일로 서버를 띄웁니다. `-ResetDb`를 주면 시작할 때 테이블을 지우고 다시 만듭니다.

macOS / Linux에서는 `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`를 사용합니다. 기본 포트는 8080이고, 종료하려면 Ctrl+C를 누릅니다.

### 샘플 계정
`dev` 프로파일로 시작하면 가상의 운영자 4명과 플레이어 12명이 들어갑니다. 이미 있는 데이터는 건드리지 않습니다.

| 로그인 ID | 레벨 |
| --- | --- |
| `disabled01` | `DISABLED` |
| `viewer01` | `VIEWER` |
| `operator01` | `OPERATOR` |
| `supervisor01` | `SUPERVISOR` |

네 계정의 암호는 `application-dev.properties`의 `app.dev.operator-password`에 공개된 로컬 개발 전용 값입니다. 다른 사람이 접근할 수 있는 곳에 `dev` 서버를 띄운다면 `--app.dev.operator-password=...` 옵션으로 바꿔야 합니다. `dev` 프로파일을 켜지 않으면 계정이 하나도 없어 로그인할 수 없습니다.

### 요청 보내 보기
IntelliJ HTTP Client로 [http/api.http](http/api.http)를 열어 위에서부터 실행하면 로그인부터 승인 흐름까지 따라 해 볼 수 있습니다. 로그인 응답의 토큰은 스크립트가 자동으로 저장해 다음 요청에 씁니다. 기본 주소와 샘플 암호는 `http/http-client.env.json`에 있습니다.

### 테스트
```powershell
.\mvnw.cmd test
```

특정 테스트만 돌리려면 클래스 이름을 줍니다.

```powershell
.\mvnw.cmd test -Dtest=ApprovalFlowIntegrationTest
```

전체 테스트가 모두 통과합니다. 테스트는 `target/` 아래에 클래스마다 별도의 SQLite 파일을 만들어 쓰며, 개발용 DB(`admin-sample-dev.db`)와 섞이지 않습니다. 테스트가 확인하는 내용은 7절을 참고하세요.

## 참고

이 프로젝트는 실무에서 경험한 운영 도구의 요구(권한, 변경 이력, 승인 흐름)를 바탕으로 AI의 도움을 받아 새로 구현한 샘플입니다. 설계 판단과 검증은 직접 수행했으며, 실제 업무 코드는 포함하지 않습니다.
