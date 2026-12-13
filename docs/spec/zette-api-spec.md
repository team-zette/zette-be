# Zette API 명세 (구현용 정리본)

| 항목 | 내용 |
|---|---|
| 원본 | 노션 「📝 API 명세서」 (8개 데이터베이스, 엔드포인트 42개), 2026-11-29 기준 |
| 보충 자료 | P0 v2 명세 (2026-11-03, 팀 공유 파일 `zette-api-p0-v2.md`). 노션 페이지에 없는 상태값·오류코드·필드 구조를 가져옴. **[v2 보충]**으로 표시 |
| 짝 문서 | `zette-erd-p0-spec.md` (테이블·칼럼·삭제 규칙) |
| 구성 | 프론트 → Spring Boot 백엔드 → Python AI 모듈. 프론트는 이 문서의 API만 호출 |
| 확정 반영 | 2026-12-01 팀 확정 4개 반영: 숫자 ID, 일정 timestamp, `ai_item_id`, `field_type` 코드값 |
| 표시 | **[협의]** 미확정, **[v2 보충]** 노션에 없고 P0 v2 명세에서 가져온 내용, **[노션 모순]** 노션 안에서 서로 맞지 않는 곳 |

노션 각 페이지의 속성은 모두 `구현여부: 미확인`, `프론트 연동: 미확인`, `배포 환경 테스트: 아니오`입니다.
노션 페이지 하단에 링크된 「공통 규칙·필드 구조」 페이지는 공유 권한 문제로 열리지 않아, 공통 규칙은 P0 v2 명세에서 가져왔습니다.

---

## 0. 구현 순서 제안

| 단계 | 우선순위 | 묶음 | 엔드포인트 수 |
|---|---|---|---|
| 1 | P0 | 인증 (Google, 로그아웃, 내 정보, 계정 삭제) | 5 |
| 2 | P0 | 문서 분석 | 4 |
| 3 | P0 | 결과 검토·확정 | 5 |
| 4 | P0 | 체크리스트 | 5 |
| 5 | P0 | 일정 | 4 |
| 6 | P1 | 외부 캘린더 (Google) | 5 |
| 7 | P2 | 관리자 | 3 |
| 8 | P3 | Kakao 로그인, 톡캘린더, 웹 푸시 알림 | 2 + 5 + 4 |

---

## 1. 공통 규칙 [v2 보충]

| 항목 | 규칙 |
|---|---|
| 기본 경로 | `/api` **[협의]** |
| 인증 | HttpOnly 세션 쿠키. 로그인 완료 시각부터 8시간 후 만료, 요청이 있어도 연장하지 않음 |
| 세션 저장 | Spring Session JDBC (ERD에서 제외된 프레임워크 테이블) |
| 쿠키 속성 | `HttpOnly; Secure; SameSite=Lax` |
| 도메인 | 프론트와 API를 같은 상위 도메인에 배치 **[협의]** |
| CORS | 프론트 주소만 허용, 프론트는 `credentials: include` |
| 요청·응답 형식 | JSON, 업로드만 `multipart/form-data` |
| 필드명 | camelCase. AI 응답의 snake_case는 백엔드가 변환 |
| 코드값 | 백엔드 상태(`itemStatus`, `confirmationStatus` 등)는 대문자, AI 결과 값(`dateType`, `reviewReasons` 등)은 원본 유지 |
| 날짜 / 시각 | `2026-11-10` / `2026-11-02T10:00:00+09:00` |
| 권한 | 로그인 관련 API 외에는 모두 로그인 필요, 본인 데이터만 접근 |
| 원본 파일 | 분석 후 삭제, 다시 제공하지 않음 |
| ID 노출 | **확정 (2026-12-01):** DB의 `bigint` ID를 JSON 숫자로 그대로 반환 (`"jobId": 123`). 경로 변수도 숫자. 노션 예시의 `job_123` 같은 문자열은 쓰지 않음 |

### 공통 오류 응답

```json
{ "code": "FILE_TOO_LARGE", "message": "파일은 25MB 이하만 업로드할 수 있습니다." }
```

| 상태 | 코드 | 의미 | 프론트 처리 |
|---|---|---|---|
| 400 | `INVALID_REQUEST` | 입력값 오류 | 입력 위치에 안내 |
| 401 | `UNAUTHENTICATED` | 미로그인 또는 세션 만료 | 로그인 안내 |
| 404 | `NOT_FOUND` | 데이터가 없거나 다른 사용자의 데이터 | 찾을 수 없음 안내 |
| 500 | `INTERNAL_ERROR` | 서버 오류 (성공으로 표시하지 않음) | 잠시 후 다시 시도 |

- 다른 사용자의 데이터에도 403이 아니라 404를 반환합니다.
- 노션 P1~P3 페이지 공통 문구: "위 표 이외의 업무별 오류는 처리·검증 규칙에 명시한 HTTP 상태와 코드를 사용합니다."

---

## 2. 인증 API

| 우선순위 | 메서드 | 경로 | 기능 | 인증 | 노션 명세 상태 |
|---|---|---|---|---|---|
| P0 | GET | `/api/auth/google` | Google 로그인 시작 | 불필요 | 초안 |
| P0 | GET | `/login/oauth2/code/google` | Google 로그인 완료 처리 | 불필요 | 초안 |
| P0 | POST | `/api/auth/logout` | 로그아웃 | 필요 | 초안 |
| P0 | GET | `/api/me` | 내 정보와 세션 확인 | 필요 | 초안 |
| P0 | DELETE | `/api/me` | 계정 및 전체 데이터 삭제 | 필요 | 협의 필요 |
| P3 | GET | `/api/auth/kakao` | Kakao 로그인 시작 | 불필요 | 협의 필요 |
| P3 | GET | `/api/auth/kakao/callback` | Kakao 로그인 콜백 | 불필요 | 협의 필요 |

### GET /api/auth/google — Google 로그인 시작
- 프론트는 API 호출이 아니라 **페이지 이동**으로 연결합니다. 요청 본문 없음.
- 처리: OAuth `state`를 만들어 보관한 뒤 Google로 이동.
- 응답: `302` → Google 인증 화면.

### GET /login/oauth2/code/google — Google 로그인 완료 처리
- Google이 호출하는 주소.

| 결과 | 처리 |
|---|---|
| 성공 | Google 계정과 사용자 연결(`user_oauth_accounts`), 세션 쿠키 발급 후 `302` 서비스 화면 |
| 취소·실패·`state` 불일치 | 세션을 만들지 않고 프론트 `FRONTEND_URL?error=GOOGLE_AUTH_FAILED`로 `302` |

### POST /api/auth/logout — 로그아웃
- 로그인 필요. 응답 `204` (본문 없음). 오류 `401`.
- 현재 세션과 인증 정보를 폐기하고 세션 쿠키·CSRF 쿠키를 만료합니다. 다른 기기의 세션은 유지합니다.
- `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로 전달합니다. 인증된 요청에서 토큰 누락·불일치 시 `403 FORBIDDEN`입니다.
- 미인증·만료된 세션은 `401 UNAUTHENTICATED`이며, 로그아웃한 쿠키로 재요청해도 `401`입니다.

### GET /api/me — 내 정보와 세션 확인
- 프론트가 로그인 여부를 확인할 때 사용. 오류 `401`.
- `userId`는 JSON 숫자이며, `email`·`name`은 제공되지 않은 경우 `null`입니다. `role`은 `USER` 또는 `ADMIN`입니다.
- `sessionExpiresAt`은 로그인 완료 시 저장한 절대 만료 시각을 한국 시간(`+09:00`), 초 단위 문자열로 반환합니다(소수점 초 버림). 세션에 저장한 만료 시각은 변경하지 않으며 조회해도 연장하지 않습니다.

```json
{
  "userId": 1,
  "email": "user@example.com",
  "name": "홍길동",
  "role": "USER",
  "sessionExpiresAt": "2026-11-02T18:00:00+09:00"
}
```

### DELETE /api/me — 계정 및 전체 데이터 삭제 (P0, 협의 필요)
- 요청 본문 없음. 사용자가 화면에서 삭제를 확인한 뒤 호출.
- 응답 `204` + 세션 쿠키 만료. 오류: `400 INVALID_REQUEST`, `401 UNAUTHENTICATED`, `404 NOT_FOUND`, `500 INTERNAL_ERROR`, `409 RETENTION_REQUIRED`(법적 보존 예외).
- 처리 규칙
  - 본인 계정, 모든 분석·실행 데이터, 외부 OAuth 토큰, 푸시 구독 삭제, **모든 세션 폐기**.
  - 처리 중 분석은 취소하고, 늦게 도착한 AI 결과는 저장하지 않음.
  - **삭제 완료 후에만** 204 반환.
  - 외부 캘린더의 실제 이벤트는 유지 → 화면에서 사전 안내.
  - `analysis_stats`는 삭제하지 않음. 계정 삭제로 취소된 분석은 통계 종료 건수에 넣지 않음 (ERD).

### GET /api/auth/kakao — Kakao 로그인 시작 (P3)
- `302` → Kakao 인증 화면. 서버에서 일회성 `state` 발급·저장.
- Google과 같은 8시간 세션 정책. 다중 제공자 범위를 함께 조정해야 함.

### GET /api/auth/kakao/callback — Kakao 로그인 콜백 (P3)

| 위치 | 이름 | 필수 | 타입 | 설명 |
|---|---|---|---|---|
| Query | `code` | 조건부 | string | 인증 성공 시 인가 코드 |
| Query | `state` | 필수 | string | 로그인 시작 시 발급된 일회성 값 |

- `302` → 서비스 화면 또는 `/login?error=KAKAO_AUTH_FAILED`.
- code/state 검증 후 세션 생성. 실패·취소·state 만료/재사용 시 세션을 만들지 않음.
- 서로 다른 제공자 계정을 **이메일만으로 자동 병합하지 않음**.
- 공통 오류 표(400/401/404/500)가 페이지에 붙어 있음.

---

## 3. 문서 분석 API

| 메서드 | 경로 | 기능 | 노션 명세 상태 |
|---|---|---|---|
| POST | `/api/analysis-jobs` | 문서 업로드, 분석 시작 | 협의 필요 |
| GET | `/api/analysis-jobs` | 내 분석 목록 | 협의 필요 |
| GET | `/api/analysis-jobs/{jobId}` | 분석 상태 조회 | 협의 필요 |
| DELETE | `/api/analysis-jobs/{jobId}` | 분석 결과 및 연결 데이터 삭제 (P0) | 협의 필요 |

모두 로그인 필요.

### POST /api/analysis-jobs — 문서 업로드, 분석 시작
- 검증을 통과하면 접수 응답을 먼저 반환하고, 백엔드가 **별도 스레드**에서 AI를 호출. 검증 실패 시 작업을 만들지 않음.
- 헤더: `Content-Type: multipart/form-data`, 세션 쿠키.

| 필드 | 필수 | 타입 | 설명 |
|---|---|---|---|
| `file` | 필수 | file | 파일 1개, 최대 25MB. 파트의 `filename`을 원본 파일명으로 사용 |

지원 형식 [v2 보충]

| 형식 | 확장자 | 상태 |
|---|---|---|
| PDF | `.pdf` | 지원 |
| HWP | `.hwp` | 지원 |
| DOCX | `.docx` | 지원 |
| 이미지 | `.jpg`, `.jpeg`, `.png` | 범위 **[협의]** |
| HWPX | `.hwpx` | 지원 여부 **[협의]** |

응답 `202`

```json
{
  "jobId": 123,
  "status": "PROCESSING",
  "fileName": "notice.pdf",
  "createdAt": "2026-11-02T10:00:00+09:00"
}
```

> 노션 Response Sample에는 `}` 뒤에 설명 문장이 붙어 있는데, 오타로 보고 제거했습니다.

| 상태 | 코드 | 의미 |
|---|---|---|
| 400 | `FILE_REQUIRED` | 파일 없음 |
| 400 | `MULTIPLE_FILES_NOT_ALLOWED` | 파일 2개 이상 |
| 400 | `FILENAME_REQUIRED` | `file` 파트의 `filename` 누락 또는 공백 (노션에서 추가) |
| 401 | `UNAUTHENTICATED` | 미로그인 |
| 413 | `FILE_TOO_LARGE` | 25MB 초과 |
| 415 | `UNSUPPORTED_FILE_TYPE` | 미지원 형식 |
| 503 | `ANALYSIS_BUSY` | 분석 대기 한도 초과, `Retry-After` 헤더 포함 |

- [v2 보충] 한 서버에서 동시 분석 수를 제한하며, 대기 시간도 전체 3분 마감에 포함.
- [v2 보충] 프론트도 형식·크기를 먼저 검사하고 백엔드가 다시 검사. 연결이 끊기면 업로드 중단, 재업로드는 새 작업.
- ERD 연관: `analysis_jobs` 생성(`deadline_at` = 접수+3분), `analysis_attempts` 기록. 임시 파일 경로는 저장하지 않고 작업 ID로 찾음.

### GET /api/analysis-jobs — 내 분석 목록

[2026-12-08 프론트 요청으로 확장] 내 문서 화면의 필터 칩·검색·정렬을 서버에서 처리합니다.

| 위치 | 이름 | 필수 | 타입 | 기본값 |
|---|---|---|---|---|
| Query | `filter` | 선택 | string | `ALL` |
| Query | `keyword` | 선택 | string | 없음 |
| Query | `page` | 선택 | integer | 0 |
| Query | `size` | 선택 | integer | 20 (1~100) |

| `filter` | 대상 |
|---|---|
| `ALL` | 전체 |
| `PROCESSING` | 분석 중 (`status = PROCESSING`) |
| `FAILED` | 분석 실패 (`FAILED`, `TIMED_OUT`) |
| `UNCONFIRMED` | `SUCCEEDED`이고 확정 전 항목이 1개 이상 |
| `CONFIRMED` | `SUCCEEDED`이고 확정 전 항목이 없음 |

- `keyword`: 파일명이나 공고 제목에 포함된 글자, 대소문자 무시, 100자 이하. [2026-12-09 변경: 공고 제목도 검색]
- 정렬: 확정 전(`UNCONFIRMED`) 문서를 먼저, 그 안에서는 지나지 않은 마감이 가까운 순 → 지난 마감이 최근인 순 → 마감 없음. 나머지는 최근 접수순.
- `counts`: 검색어에 맞는 문서의 상태별 개수. 상태 필터와 관계없이 셉니다.

응답 `200` / 오류 `400 INVALID_REQUEST`(잘못된 `filter`·`page`·`size`, 100자 넘는 `keyword`), `401`

```json
{
  "items": [
    {
      "jobId": 123,
      "fileName": "notice.pdf",
      "title": "2026년 청년 월세 지원사업 참여자 모집 공고",
      "status": "SUCCEEDED",
      "processingStage": null,
      "createdAt": "2026-11-02T10:00:00+09:00",
      "completedAt": "2026-11-02T10:01:12+09:00",
      "failureCode": null,
      "itemCount": 12,
      "confirmedCount": 9,
      "unconfirmedCount": 3,
      "excludedCount": 1,
      "todoCount": 6,
      "todoDoneCount": 4,
      "scheduleCount": 2,
      "deadline": "2026-11-10T18:00:00+09:00",
      "deadlineHasTime": true,
      "deadlineConfirmed": false
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "counts": { "all": 8, "processing": 1, "failed": 1, "unconfirmed": 3, "confirmed": 3 }
}
```

| 필드 | 설명 |
|---|---|
| `failureCode` | 실패·시간초과 작업의 실패 코드 (상태 조회의 `failure.code`와 같은 값). 그 외 null |
| `itemCount` | 제외하지 않은 항목 수 (`confirmedCount + unconfirmedCount`) |
| `confirmedCount` | `CONFIRMED` 항목 수 |
| `unconfirmedCount` | 확정 전 항목 수 (`DRAFT`, `NEEDS_RECONFIRM`). 제외 항목은 빼고 셈 |
| `excludedCount` | 제외한 항목 수 |
| `todoCount` | [2026-12-09 변경] 체크리스트 전체 항목 수 (완료 포함, 삭제한 항목 제외). 체크리스트가 없으면 0. (이전: 분석 결과의 `REQUIRED_ACTION` 항목 수) |
| `title` | [2026-12-09 추가] 공고 제목. 없으면 `null` (화면에서는 파일명으로 대신 표시) |
| `todoDoneCount` | [2026-12-09 추가] 체크리스트에서 완료한 항목 수. 체크리스트가 없으면 0. 화면의 "할 일 2/6 남음" 표시용 |
| `scheduleCount` | 이 문서로 만든 일정 수 (삭제된 일정 제외) |
| `deadline` | 날짜만 있으면 `2026-11-10`, 시각까지 있으면 `2026-11-10T18:00:00+09:00`. 없으면 null |
| `deadlineHasTime` | 마감에 시각이 있는지. 마감이 없으면 null |
| `deadlineConfirmed` | 일정으로 만든 마감이면 true, AI가 찾은 최종 마감 항목 값이면 false. 마감이 없으면 null |

마감 규칙
- 일정(`schedules`, `type = DEADLINE`)이 있으면 그 마감을 씁니다.
- 없으면 제외하지 않은 최종 마감(`FINAL_DEADLINE`) 항목의 현재 값(수정값 우선)을 씁니다. 날짜는 일정 생성과 같은 규칙으로 읽습니다 (`date_range`는 끝 날짜, `ambiguous`·`conflict`·`relative_deadline`·`ongoing`·`first_come_first_served`는 마감 없음).
- 여러 개면 지나지 않은 것 중 가장 가까운 것, 모두 지났으면 가장 최근 것. 날짜만 있는 마감은 그날이 끝날 때까지 지나지 않은 것으로 봅니다.

### GET /api/analysis-jobs/{jobId} — 분석 상태 조회
- 프론트는 `PROCESSING`인 동안 2초마다 호출 **[협의]**. 백엔드의 AI 재시도는 프론트에 노출하지 않음.
- 실행·재시도 중에는 `PROCESSING`, 전체 마감에 도달하면 `TIMED_OUT`.
- 응답 `200` / 오류 `401`, `404`.
- [2026-12-09 추가] `title`: 공고 제목. 분석 성공 후 AI가 찾은 값이며, 분석 전·실패·못 찾은 경우 `null` → 화면에서는 파일명으로 대신 표시.
- [2026-12-10 추가] `processingStage`: `PROCESSING`일 때의 단계. `QUEUED`(순서 기다리는 중, 실행 중인 시도 없음) / `ANALYZING`(AI 분석 중, 실행 중인 시도 있음). `PROCESSING`이 아니면 `null`. 분석은 동시 실행 1건이라 여러 문서를 연달아 올리면 뒤 문서는 `QUEUED`로 기다림. 목록 응답에도 같은 필드가 있음.

`status` 값 [v2 보충]

| `status` | 의미 | 원본 파일 | 프론트 처리 |
|---|---|---|---|
| `PROCESSING` | 대기 또는 분석 중 (`processingStage`로 구분) | 임시 보관 | 대기·분석 중 표시 |
| `SUCCEEDED` | 분석 완료 | 삭제됨 | 결과 검토 화면으로 이동 |
| `FAILED` | 최종 실패 | 삭제됨 | 실패 원인과 재업로드 안내 |
| `TIMED_OUT` | 3분 초과 | 삭제됨 | 시간초과와 재업로드 안내 |

```json
{
  "jobId": 123,
  "status": "PROCESSING",
  "processingStage": "ANALYZING",
  "fileName": "notice.pdf",
  "title": null,
  "createdAt": "2026-11-02T10:00:00+09:00",
  "completedAt": null,
  "failure": null
}
```

```json
{
  "jobId": 123,
  "status": "FAILED",
  "processingStage": null,
  "fileName": "notice.pdf",
  "title": null,
  "createdAt": "2026-11-02T10:00:00+09:00",
  "completedAt": "2026-11-02T10:00:20+09:00",
  "failure": {
    "code": "DOCUMENT_UNREADABLE",
    "message": "문서를 읽을 수 없습니다. 다른 파일로 다시 업로드해 주세요.",
    "reuploadGuide": "USE_DIFFERENT_FILE"
  }
}
```

`failure.code` [v2 보충]

| 코드 | 발생 원인 | `status` |
|---|---|---|
| `INVALID_DOCUMENT` | AI `input_validation`: 암호화, 형식 불일치 등 | `FAILED` |
| `DOCUMENT_UNREADABLE` | AI `parsing`: 손상 등 | `FAILED` |
| `OCR_FAILED` | AI `ocr` | `FAILED` |
| `ANALYSIS_FAILED` | AI `inference`, `output_validation`, `internal`, AI 호출 오류, 결과 저장 실패 | `FAILED` |
| `ANALYSIS_TIMED_OUT` | AI `timeout` 또는 백엔드 3분 초과 | `TIMED_OUT` |

| `reuploadGuide` | 기준 | 안내 |
|---|---|---|
| `USE_DIFFERENT_FILE` | AI `requires_reupload=true` | 다른 파일로 다시 업로드 |
| `RETRY_SAME_FILE` | AI `requires_reupload=false` 또는 AI 응답 없음 | 같은 파일로 다시 시도 가능 |

- `message`는 AI 진단 메시지가 아니라 백엔드가 코드별로 정한 문구.

### DELETE /api/analysis-jobs/{jobId} — 분석 결과 및 연결 데이터 삭제 (P0)
- Path `jobId` 필수. 응답 `204`. 오류: 400/401/404/500 공통 + 아래.
- 처리 규칙
  - 소유자만 삭제.
  - 초안·확정 결과·근거·반영 대기 변경·연결 체크리스트·내부 일정을 함께 **영구 삭제** (ERD: attempts, items, pending_changes, checklists, schedules).
  - 처리 중이면 `409 ANALYSIS_IN_PROGRESS` → 종료 후 재요청.
  - 삭제 후 재조회·재삭제는 `404`.
  - ~~법적 보존 예외 시 `409 RETENTION_REQUIRED`, 완료로 응답하지 않음.~~ [2026-12-09 결정: 만들지 않음] 원본 파일은 분석 후 바로 지우고, 결제 기록 같은 법정 보관 데이터가 없어서 보존 예외가 생기지 않음.
  - 외부 캘린더 이벤트는 삭제하지 않음. 원본·변환·임시 파일이 남았는지도 검사.
  - `analysis_stats`는 삭제하지 않음.
- [2026-12-09 구현]
  - 작업 행을 잠근 뒤(확정·체크리스트·일정 생성과 같은 순서) 상태를 확인하고 `analysis_jobs` 행을 지움. 하위 데이터는 DB 연쇄 삭제(ON DELETE CASCADE).
  - `PROCESSING`이면 `409 ANALYSIS_IN_PROGRESS` ("분석 중인 문서는 삭제할 수 없습니다. 분석이 끝난 뒤 다시 시도해 주세요."). `FAILED`·`TIMED_OUT`은 삭제 가능.
  - 남은 임시 파일이 있으면 함께 지움. 시간초과 뒤 늦게 온 AI 결과는 작업이 없으므로 저장되지 않음.
  - 없거나 다른 사용자의 작업, 이미 삭제한 작업은 `404 NOT_FOUND`.

---

## 4. 결과 검토·확정 API

| 메서드 | 경로 | 기능 | 노션 명세 상태 |
|---|---|---|---|
| GET | `/api/analysis-jobs/{jobId}/result` | 분석 결과와 근거 조회 | 초안 |
| PATCH | `/api/analysis-items/{itemId}` | 항목 수정·제외 | 초안 |
| POST | `/api/analysis-jobs/{jobId}/confirm` | 항목 확정 | 초안 |
| GET | `/api/analysis-jobs/{jobId}/pending-changes` | 반영 대기 변경 조회 | 협의 필요 → 2026-12-10 구현 |
| POST | `/api/analysis-jobs/{jobId}/pending-changes/resolve` | 변경 반영·무시 | 협의 필요 → 2026-12-10 구현 |

모두 로그인 필요, 분석 작업의 소유자만 접근.

### 4.1 분석 항목 객체 (결과 조회·항목 수정 응답에 공통)

| 필드 | 타입 | 설명 | ERD 칼럼 (`analysis_items`) |
|---|---|---|---|
| `itemId` | integer | 백엔드가 발급한 항목 ID | `id` |
| `itemStatus` | string | 아래 표 | |
| `sourceValue` | string \| null | 원문 값 | |
| `title` | string \| null | AI가 생성한 항목 제목. 사용자가 확정값을 수정하지 않은 경우 일정·체크리스트 이름 생성에 사용 | `title` |
| `normalizedValue` | object \| null | 필드별 구조화 값 (4.2) | `normalized_value` (json) |
| `evidenceQuote` | string \| null | 원문 근거 | |
| `sourceLocation` | object | 원문 위치 (4.3) | |
| `reviewRequired` | boolean | 검토 필요 여부 | |
| `reviewReasons` | string[] | 검토 사유 코드 (AI 값 그대로, 예: `date_incomplete`) | |
| `reviewNote` | string \| null | 검토 사유 설명 | |
| `editedValue` | object \| null | 사용자 수정값 `{ text, normalizedValue }` | `edited_value` (json) |
| `excluded` | boolean | 제외 여부 | |
| `confirmationStatus` | string | 확정 상태 | `confirmation_status` |
| `confirmedValue` | object \| null | 마지막으로 확정한 값 `{ text, normalizedValue }`. 확정한 적 없거나 "제외로 확정"이면 null [2026-12-09 추가] | `confirmed_value` (json) |
| `confirmedAt` | string \| null | 마지막 확정 시각 | |

- [2026-12-09 추가] `confirmedValue`는 재확정이 필요한(`NEEDS_RECONFIRM`) 항목을 이전 확정값으로 되돌릴 때 쓴다. 재확정하기 전까지 이전 값이 그대로 남는다.

> 정확한 칼럼 이름은 `zette-erd-p0-spec.md`의 `analysis_items` 표를 기준으로 하세요. 위 칼럼 칸은 관계도에 나온 것만 적었습니다.

[v2 보충] `itemStatus`

| 값 | 의미 | 값과 근거 | 화면 표시 |
|---|---|---|---|
| `PRESENT` | 값과 근거 있음 | 있음 | 값과 근거 표시 |
| `NOT_FOUND` | 문서에서 찾지 못함 | 없음 | 찾지 못했다고 표시 |
| `INSUFFICIENT_EVIDENCE` | 값을 확정할 근거 부족 | 원문과 근거만 있음 | 검토 필요 강조 |
| `NOT_APPLICABLE` | 문서 성격상 해당 없음 | 없음 | 해당 없음 표시 |

- 근거를 전혀 찾지 못한 값은 현재 AI 계약에서 실행 전체 실패로 처리됨. 성공 결과에 담도록 바뀌면 `evidenceQuote=null` 표시 규칙 추가 **[협의]**.

[v2 보충] `confirmationStatus`

| 값 | 의미 |
|---|---|
| `DRAFT` | 미확정 |
| `CONFIRMED` | 확정 |
| `NEEDS_RECONFIRM` | 확정 후 수정되어 재확정 필요 |

### 4.2 결과 필드 6개와 `normalizedValue` 구조 [v2 보충]

| 결과 필드 | 내용 | `normalizedValue` 주요 필드 |
|---|---|---|
| `eligibilityConditions` | 신청 조건 | `subject`, `attribute`, `comparator`, `value`, `unit`, `condition`, `exceptions` |
| `periods` | 기간 | `dateType`, `startIso`, `endIso`, `timezone`, `precision`, `conflictValues`, `notes` |
| `finalDeadlines` | 최종 마감일 | `periods`와 같음 |
| `requiredDocuments` | 제출 서류 | `name`, `requiredness`, `condition`, `alternativeGroupId`, `acceptedFormats`, `issuer`, `recencyRequirement` |
| `applicationMethods` | 신청 방법 | `channel`, `endpoint`, `actor`, `prohibitedChannels`, `notes` |
| `requiredActions` | 해야 할 일 | `action`, `actor`, `timingRelation`, `dueDate`, `mandatory`, `condition`, `dependencyItemIds`, `notes` |

- 결과 필드 ↔ `field_type` (확정): `eligibilityConditions`=`ELIGIBILITY_CONDITION`, `periods`=`PERIOD`, `finalDeadlines`=`FINAL_DEADLINE`, `requiredDocuments`=`REQUIRED_DOCUMENT`, `applicationMethods`=`APPLICATION_METHOD`, `requiredActions`=`REQUIRED_ACTION`.
- `dateType` 예시 값: `time_unspecified`, `exact_date`. `precision` 예시: `date`.

### 4.3 `sourceLocation` 구조 [v2 보충]

| 필드 | 설명 |
|---|---|
| `locatorType` | `pdf_text`, `pdf_table`, `docx_paragraph`, `docx_table_cell`, `hwp_section`, `image_region`, `document_scope`, `web_context` |
| `page` | 페이지, 1부터 |
| `section` | 절 또는 제목 |
| `paragraphIndex` | 문단 번호, 0부터 |
| `tableIndex` | 표 번호, 0부터 |
| `cell` | 표의 셀 |
| `imageRegion` | 이미지 영역 |
| `locatorText` | 위치를 찾기 위한 문구 |
| `locationNote` | 위치 설명 |

### GET /api/analysis-jobs/{jobId}/result — 분석 결과와 근거 조회
- 항목과 근거를 한 번에 반환. **6개 필드는 항상 있으며 각각 항목이 1개 이상.**
- 응답 `200`. 오류: `401 UNAUTHENTICATED`, `404 NOT_FOUND`, `409 RESULT_NOT_READY`(분석 완료 전이거나 실패한 작업).
- [2026-12-09 추가] `completedAt`: 분석 완료 시각 (검토 화면의 "분석 일시"). 상태 조회의 `completedAt`과 같은 값.
- [2026-12-09 추가] `title`: 공고 제목. AI가 찾지 못하면 `null` → 화면에서는 파일명으로 대신 표시.
- [2026-12-09 추가] `documentStatistics`: 페이지 수, 인식한 표 수, 분석한 문단 수, OCR 처리한 페이지 수. 각 값은 0 이상 정수이고, 파일 형식상 셀 수 없거나 받지 못했으면 `null`.

```json
{
  "jobId": 123,
  "fileName": "notice.pdf",
  "completedAt": "2026-11-02T10:01:00+09:00",
  "title": "2026년 청년 월세 지원사업 참여자 모집 공고",
  "documentStatistics": {
    "pageCount": 5,
    "tableCount": null,
    "paragraphCount": 70,
    "ocrPageCount": 0
  },
  "fields": {
    "eligibilityConditions": [
      {
        "itemId": 10,
        "itemStatus": "NOT_FOUND",
        "sourceValue": null,
        "normalizedValue": null,
        "evidenceQuote": null,
        "sourceLocation": {
          "locatorType": "document_scope",
          "page": null, "section": null, "paragraphIndex": null,
          "tableIndex": null, "cell": null, "imageRegion": null,
          "locatorText": null,
          "locationNote": "문서 전체에서 신청 조건을 찾지 못함"
        },
        "reviewRequired": false,
        "reviewReasons": [],
        "reviewNote": null,
        "editedValue": null,
        "excluded": false,
        "confirmationStatus": "DRAFT",
        "confirmedValue": null,
        "confirmedAt": null
      }
    ],
    "periods": ["항목 1개 이상"],
    "finalDeadlines": [
      {
        "itemId": 11,
        "itemStatus": "PRESENT",
        "sourceValue": "2026년 11월 10일까지",
        "normalizedValue": {
          "dateType": "time_unspecified",
          "startIso": "2026-11-10",
          "endIso": "2026-11-10",
          "timezone": null,
          "precision": "date",
          "conflictValues": [],
          "notes": null
        },
        "evidenceQuote": "신청은 2026년 11월 10일까지 가능합니다.",
        "sourceLocation": {
          "locatorType": "pdf_text",
          "page": 1, "section": "신청 안내", "paragraphIndex": 2,
          "tableIndex": null, "cell": null, "imageRegion": null,
          "locatorText": "2026년 11월 10일까지",
          "locationNote": null
        },
        "reviewRequired": true,
        "reviewReasons": ["date_incomplete"],
        "reviewNote": "마감 시각이 문서에 없습니다.",
        "editedValue": null,
        "excluded": false,
        "confirmationStatus": "DRAFT",
        "confirmedValue": null,
        "confirmedAt": null
      }
    ],
    "requiredDocuments": ["항목 1개 이상"],
    "applicationMethods": ["항목 1개 이상"],
    "requiredActions": ["항목 1개 이상"]
  }
}
```

### PATCH /api/analysis-items/{itemId} — 항목 수정·제외
- **보낸 값만 변경.** `editedValue: null`이면 수정값 취소.

| 위치 | 이름 | 필수 | 타입 | 설명 |
|---|---|---|---|---|
| Path | `itemId` | 필수 | integer | |
| Body | `editedValue` | 선택 | object | 수정값 `{ text, normalizedValue }`, null이면 수정 취소 |
| Body | `excluded` | 선택 | boolean | 제외 여부 |

```json
{
  "editedValue": {
    "text": "2026년 11월 12일까지",
    "normalizedValue": {
      "dateType": "exact_date",
      "startIso": "2026-11-12",
      "endIso": "2026-11-12",
      "timezone": null,
      "precision": "date",
      "conflictValues": [],
      "notes": null
    }
  },
  "excluded": false
}
```

- 응답 `200`: 변경된 항목 1개 (4.1 구조). 노션 예시는 확정 항목을 수정해 `confirmationStatus: "NEEDS_RECONFIRM"`, `confirmedAt` 유지된 경우.
- 오류: `400`, `401`, `404`.
- [v2 보충] 규칙

| 규칙 | 내용 |
|---|---|
| 현재 값 | `editedValue`가 있으면 AI 값보다 우선 |
| 재수정 | `CONFIRMED` 항목을 변경하면 `NEEDS_RECONFIRM` |
| 반영 시점 | 재확정 전에는 체크리스트·일정에 반영하지 않음 (ERD: 재확정 전까지 `confirmed_value` 사용) |
| 권한 | 항목이 속한 분석 작업의 소유자만 |

### POST /api/analysis-jobs/{jobId}/confirm — 항목 확정
- **선택한 항목만** 확정. AI 결과는 자동 확정하지 않음.

```json
{ "itemIds": [11, 12] }
```

응답 `200`

```json
{ "confirmedItemIds": [11, 12], "pendingChangeCount": 1 }
```

| 상태 | 코드 | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 빈 목록 또는 이 작업의 항목이 아님 |
| 401 | `UNAUTHENTICATED` | 미로그인 |
| 404 | `NOT_FOUND` | 없거나 다른 사용자의 작업 |
| 409 | `RESULT_NOT_READY` | [2026-12-08 구현] 분석 중이거나 실패한 작업 (결과 조회와 같음) |
| ~~409~~ | ~~`ITEM_EXCLUDED`~~ | [2026-12-08 프론트 협의로 삭제] 제외한 항목도 확정 가능 (아래 참고) |
| 409 | `ITEM_HAS_NO_VALUE` | `NOT_FOUND`, `NOT_APPLICABLE` 항목을 값 입력 없이 확정 |

[2026-12-08 구현]
- `confirmed_value`는 `{ "text", "normalizedValue" }` 모양 (일정·체크리스트 생성이 읽는 모양). 수정값이 있으면 수정값 그대로, 없으면 `text` = `sourceValue`, `normalizedValue` = AI 구조화 값.
- 하나라도 오류면 아무것도 확정하지 않음. 같은 ID는 한 번만 처리하고, `confirmedItemIds`는 요청 순서.
- 이미 확정한 항목은 그대로 두고(`confirmedAt` 유지) `confirmedItemIds`에 포함.
- `INSUFFICIENT_EVIDENCE` 항목은 값 입력 없이 확정 가능 (명세의 409 대상이 아님).
- [2026-12-08 프론트 협의] 제외한 항목도 확정 가능 = "제외로 확정". `confirmationStatus`는 `CONFIRMED`, `confirmed_value`는 null이며 체크리스트·일정 생성에서 빠짐. 이미 만든 체크리스트·일정에서 빼는 것은 반영 대기 변경(`DELETE`)으로 사용자 확인 후 처리.
- ~~반영 대기 변경은 아직 만들지 않아 `pendingChangeCount`는 항상 0.~~ → [2026-12-10 구현] 다시 확정한(`NEEDS_RECONFIRM` → `CONFIRMED`) 항목으로 만든 체크리스트 항목·일정이 있으면 반영 대기 변경을 만듦 (규칙은 아래 반영 대기 변경 절). `pendingChangeCount` = 확정 후 이 문서의 **처리 전 변경 전체** 수 (이번 요청 것만이 아님). 0보다 크면 프론트는 모달로 목록을 보여 주고 반영·무시를 받음. 확정해도 기존 체크리스트·일정은 바로 바뀌지 않음.
- 같은 항목의 수정과 확정이 겹치면 항목 행 잠금으로 순서대로 처리.

- [v2 보충] 제외한 항목은 재확정 시 확정 결과에서 빠짐.
- [v2 보충] 기존 체크리스트·일정에 영향이 있으면 바로 덮어쓰지 않고 **반영 대기 변경**(`pending_changes`)을 만듦. 그 개수가 `pendingChangeCount`.
- ERD: 확정 시 `confirmed_value`에 현재 값(`edited_value` 우선, 없으면 `normalized_value`)을 복사. 제외 항목 재확정은 `confirmed_value`를 비우는 안으로 **확정** (2026-12-08 프론트 협의, A안).

### 반영 대기 변경 규칙 [2026-12-10 구현]

프론트 협의(2026-12-08)와 백엔드 팀원 협의(2026-12-10)로 정한 규칙.

| 재확정 결과 | 체크리스트 항목 | 일정 |
|---|---|---|
| 제외로 확정 | `DELETE` | `DELETE` |
| 이름(확정값 `text`)이 바뀜 | `UPDATE` (이름) | `UPDATE` (이름) |
| 날짜가 바뀜 | - | `UPDATE` (종류·날짜) |
| 새 값에 확정 날짜가 없음 ("추후 공지" 등) | - | `DELETE` |
| 결과가 지금 대상 값과 같음 | 만들지 않음 | 만들지 않음 |

- 대상은 그 항목으로 만든(`source_item_id`) 삭제되지 않은 체크리스트 항목·일정만. 처음 확정한 항목(아직 대상이 없음)은 변경을 만들지 않음 (`CREATE`는 후속 작업).
- **바뀐 부분만** 변경: 이전 확정값과 새 확정값을 비교해 이름·날짜 중 실제로 바뀐 것만 `after`에 넣고, 나머지는 지금 대상 값을 그대로 둠 → 사용자가 직접 고친 일정 날짜·이름이 보존됨.
- 이름·날짜 계산은 체크리스트·일정 생성과 같은 규칙 (사용자 수정 `text` → AI `title` → 확정 `text` → `sourceValue`, 255자).
- 대상마다 처리 전 변경은 **최신 1개**. 다시 확정하면 앞선 변경을 지우고 새로 만들며, 앞선 변경에서 바뀐 부분은 이어받음. 결과가 지금 대상 값과 같아지면 앞선 변경만 지우고 끝.
- 사용자가 대상(체크리스트 항목·일정)을 직접 삭제하면 그 변경은 조회·개수에서 빠짐.

### GET /api/analysis-jobs/{jobId}/pending-changes — 반영 대기 변경 조회 (협의 필요)

[2026-12-10 구현] 아래 초안과 다른 점
- `sourceItemId`(변경을 일으킨 분석 항목 ID) 추가 → 모달에서 어떤 항목 때문인지 표시용.
- `changeType`은 지금 `UPDATE`, `DELETE`만 나옴.
- `before`는 변경을 만든 시점의 대상 값, `after`는 반영할 값 (`DELETE`면 null). 체크리스트 항목은 `{ "name" }`, 일정은 `{ "type", "name", "startDate", "endDate", "deadline" }` 전체 (날짜는 일정 조회 응답과 같은 모양: 종일이면 `YYYY-MM-DD`, 아니면 `+09:00` 시각).
- 처리 전(`PENDING`) 변경만 변경 ID 오름차순. 없으면 `{"items": []}`.

```json
{
  "items": [
    {
      "changeId": 41,
      "sourceItemId": 12,
      "targetType": "SCHEDULE",
      "targetId": 31,
      "changeType": "UPDATE",
      "before": { "type": "DEADLINE", "name": "서류 제출 마감", "startDate": null, "endDate": null, "deadline": "2026-11-10" },
      "after": { "type": "DEADLINE", "name": "서류 제출 마감", "startDate": null, "endDate": null, "deadline": "2026-11-12T18:00+09:00" }
    },
    {
      "changeId": 42,
      "sourceItemId": 15,
      "targetType": "CHECKLIST_ITEM",
      "targetId": 7,
      "changeType": "DELETE",
      "before": { "name": "주민등록등본" },
      "after": null
    }
  ]
}
```

초안:
응답 `200` / 오류 `401`, `404`

```json
{
  "items": [
    {
      "changeId": 41,
      "targetType": "SCHEDULE",
      "targetId": 31,
      "changeType": "UPDATE",
      "before": { "name": "서류 제출 마감", "deadline": "2026-11-10" },
      "after":  { "name": "서류 제출 마감", "deadline": "2026-11-12" }
    }
  ]
}
```

| 필드 | 값 [v2 보충] |
|---|---|
| `targetType` | `CHECKLIST_ITEM`, `SCHEDULE` |
| `changeType` | `CREATE`, `UPDATE`, `DELETE` |

- ERD: `CREATE`는 대상이 아직 없어 대상 FK가 비어 있음. `targetId`는 `checklist_item_id`/`schedule_id` 중 값이 있는 쪽. `CREATE`일 때 `targetId`는 null로 보는 것이 자연스러움 (명시 없음).

### POST /api/analysis-jobs/{jobId}/pending-changes/resolve — 변경 반영·무시 (협의 필요)

| 위치 | 이름 | 필수 | 타입 |
|---|---|---|---|
| Path | `jobId` | 필수 | integer |
| Body | `applyChangeIds` | 필수 | integer[] |
| Body | `discardChangeIds` | 필수 | integer[] |

```json
{ "applyChangeIds": [41], "discardChangeIds": [] }
```

- 응답 `200`: 처리 후 **남은** 변경 목록 (조회 API와 같은 구조, 모두 처리되면 `{"items": []}`).
- 오류: `400`, `401`, `404`.
- 수정 내용 반영 방식 자체가 백엔드 **[협의]** 항목.

[2026-12-10 구현]
- 반영: 체크리스트 `UPDATE`는 이름만 덮어쓰고 **완료 체크는 유지**, `DELETE`는 삭제 시각 기록. 일정 `UPDATE`는 `after` 값으로 덮어씀 (사용자가 고친 일정도, 2026-12-09 결정), `DELETE`는 삭제 시각 기록.
- 무시: 대상은 그대로, 변경 상태만 `DISCARDED`. 분석 항목은 확정 상태 그대로 (항목 확정값과 체크리스트·일정이 달라질 수 있음 = 사용자 선택).
- 처리한 변경은 지우지 않고 `status`(`APPLIED`/`DISCARDED`)와 `resolved_at` 기록.
- 이미 처리한 변경 ID는 **건너뜀** (오류 아님, 버튼을 두 번 눌러도 안전).
- 대상이 그사이 삭제됐으면 반영하지 않고 `DISCARDED`로 처리.
- 체크리스트·일정 반영은 한 트랜잭션. 하나라도 실패하면 전부 취소.
- `400 INVALID_REQUEST`: 배열 누락, 두 배열 모두 비어 있음, 두 배열에 같은 ID, 이 문서의 변경이 아닌 ID, 0 이하 ID. 배열 안 중복 ID는 한 번만 처리.
- `404 NOT_FOUND`: 작업이 없거나 다른 사용자의 작업.

---

## 5. 체크리스트 API

| 메서드 | 경로 | 기능 |
|---|---|---|
| POST | `/api/checklists` | 체크리스트 생성 |
| GET | `/api/checklists` | 체크리스트 목록 |
| GET | `/api/checklists/{checklistId}` | 체크리스트 상세 |
| PATCH | `/api/checklist-items/{itemId}` | 항목명·완료 상태 변경 |
| DELETE | `/api/checklist-items/{itemId}` | 항목 삭제 |

모두 P0, 노션 명세 상태 "초안", 로그인 필요. 노션 페이지에 백엔드 담당자가 지정되어 있지 않음.

[v2 보충] 생성 규칙

| 규칙 | 내용 |
|---|---|
| 단위 | 분석 작업 1개당 체크리스트 1개 (`checklists.job_id` UNIQUE) |
| 원천 | **확정된**(`CONFIRMED`) 제외하지 않은 `requiredDocuments`, `requiredActions` 항목 |
| 항목 이름 | [2026-12-13 구현] 사용자 수정 `text` → AI `title` → 확정값의 `text` → `sourceValue` 순서. 모두 비어 있으면 만들지 않음, 255자 초과는 자름 |
| 항목 순서 | [2026-12-08 구현] 서류 → 할 일, 각각 분석 결과의 정렬 순서 |
| 대체 서류 | [2026-12-08 구현] "A 또는 B"는 나누지 않고 분석 항목 1개 = 체크리스트 항목 1개 (`checklist_items.source_item_id` UNIQUE) |
| 이미 있을 때 | [2026-12-08 구현] 나중에 확정한 항목이 있어도 추가하지 않고 기존 체크리스트를 돌려줌 (반영 대기 변경에서 다룸) |
| 공동 편집 | 없음, 소유자만 변경 |
| 삭제된 항목 | `deleted_at`이 찍힌 항목은 조회에서 제외하고, 재확정해도 다시 제안하지 않음 (ERD) |

### 체크리스트 항목 객체

| 필드 | 타입 | 설명 |
|---|---|---|
| `itemId` | integer | 체크리스트 항목 ID |
| `sourceItemId` | integer | 원본 분석 항목 ID |
| `sourceType` | string | 원본 분석 항목의 `field_type`으로 만듦. 서류는 `REQUIRED_DOCUMENT`, 할 일은 `REQUIRED_ACTION` (확정) |
| `name` | string | 항목 이름 |
| `completed` | boolean | 완료 여부 |

### POST /api/checklists — 체크리스트 생성

```json
{ "jobId": 123 }
```

- 응답: 새로 만들면 `201`, 이미 있으면 기존 체크리스트와 `200` (멱등).

```json
{
  "checklistId": 5,
  "jobId": 123,
  "title": "2026년 청년 월세 지원사업 참여자 모집 공고",
  "fileName": "notice.pdf",
  "items": [
    {
      "itemId": 21,
      "sourceItemId": 12,
      "sourceType": "REQUIRED_DOCUMENT",
      "name": "주민등록등본",
      "completed": false
    }
  ],
  "deadline": "2026-11-10",
  "deadlineHasTime": false,
  "deadlineConfirmed": false,
  "confirmedAt": "2026-11-02T10:00:00+09:00",
  "createdAt": "2026-11-02T10:05:00+09:00"
}
```

- [2026-12-09 추가] `deadline`, `deadlineHasTime`, `deadlineConfirmed`: 이 문서의 마감. 내 문서 목록(`GET /api/analysis-jobs`)과 같은 값·규칙 (일정으로 만든 마감 우선, 없으면 제외하지 않은 최종 마감 항목의 현재 값, 여러 개면 지나지 않은 것 중 가장 가까운 것). 마감이 없으면 셋 다 null.
- [2026-12-09 추가] `confirmedAt`: 이 문서에서 마지막으로 항목을 확정한 시각. 확정한 항목이 없으면 null.

| 상태 | 코드 | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | `jobId`가 없거나 1 미만 |
| 401 | `UNAUTHENTICATED` | 미로그인 |
| 404 | `NOT_FOUND` | 없거나 다른 사용자의 작업 |
| 409 | `NO_CONFIRMED_ITEMS` | 체크리스트로 만들 확정 항목 없음 |

- [2026-12-09 변경] `title`은 공고 제목(분석 작업의 `title`), AI가 찾지 못했으면 `null`. `fileName`은 원본 파일명. 문서 목록과 같은 값이며, 화면은 "제목 우선, 없으면 파일명에서 확장자를 뗀 값"으로 표시. (이전: `title`이 파일명) 목록 응답도 같음.
- 같은 작업으로 동시에 요청해도 체크리스트는 1개만 만들어짐 (작업 행 잠금, 일정 생성과 같은 방식).

### GET /api/checklists — 체크리스트 목록
- Query `page`, `size` (선택). 기본값은 노션에 없으나 응답 예시가 `page: 0, size: 20` → 분석 목록과 같게 0/20.
- [2026-12-08 구현] 최근 생성순. `size`는 1~100, 범위 밖이면 `400 INVALID_REQUEST`.
- 응답 `200` / 오류 `400`, `401`.

```json
{
  "items": [
    {
      "checklistId": 5,
      "jobId": 123,
      "title": "2026년 청년 월세 지원사업 참여자 모집 공고",
      "fileName": "notice.pdf",
      "totalCount": 5,
      "completedCount": 2,
      "deadline": "2026-11-10",
      "deadlineHasTime": false,
      "deadlineConfirmed": false,
      "createdAt": "2026-11-02T10:05:00+09:00"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1
}
```

- `totalCount`/`completedCount`는 삭제 표시된 항목을 빼고 셈 [2026-12-08 구현].
- 마감 필드는 상세와 같음 [2026-12-09 추가]. `confirmedAt`은 목록에 없음.

### GET /api/checklists/{checklistId} — 체크리스트 상세
- 응답 `200`: 생성 응답과 같은 구조. 오류 `401`, `404`.

### PATCH /api/checklist-items/{itemId} — 항목명·완료 상태 변경

| 위치 | 이름 | 필수 | 타입 |
|---|---|---|---|
| Path | `itemId` | 필수 | integer |
| Body | `name` | 선택 | string |
| Body | `completed` | 선택 | boolean |

```json
{ "name": "주민등록등본 1부", "completed": true }
```

- 응답 `200`: 변경된 항목 객체. 오류 `400`, `401`, `404`.
- [2026-12-08 구현] 보낸 값만 변경. `name`·`completed` 중 하나 이상 필요, `name`은 앞뒤 공백을 빼고 1~255자, `completed`는 boolean. 그 외는 `400 INVALID_REQUEST`.
- [2026-12-08 구현] 다른 사용자의 항목, 삭제한 항목은 `404 NOT_FOUND`. 같은 항목 동시 변경은 항목 행 잠금으로 순서대로 처리.

### DELETE /api/checklist-items/{itemId} — 항목 삭제
- 응답 `204`. 오류 `401`, `404`.
- ERD: 행을 지우지 않고 `deleted_at` 기록 (소프트 삭제).
- [2026-12-08 구현] 이미 삭제한 항목은 `404 NOT_FOUND`. 삭제한 항목은 상세·목록 개수에서 빠지고, 체크리스트 생성을 다시 요청해도 되살아나지 않음.

---

## 6. 일정 API (서비스 내부 일정)

| 메서드 | 경로 | 기능 |
|---|---|---|
| POST | `/api/schedules` | 일정 생성 |
| GET | `/api/schedules` | 일정 목록 |
| PATCH | `/api/schedules/{scheduleId}` | 일정 수정 |
| DELETE | `/api/schedules/{scheduleId}` | 일정 삭제 |

모두 P0, 노션 명세 상태 "초안", 로그인 필요. 이메일·푸시 알림 없음.

### 일정 객체

| 필드 | 타입 | 설명 |
|---|---|---|
| `scheduleId` | integer | 일정 ID |
| `jobId` | integer | 분석 작업 ID |
| `sourceItemId` | integer | 원본 분석 항목 ID (`schedules.source_item_id` UNIQUE) |
| `type` | string | `PERIOD` 또는 `DEADLINE` |
| `name` | string | 일정 이름 |
| `startDate` | string \| null | 기간 시작 (날짜 또는 시각) |
| `endDate` | string \| null | 기간 종료 |
| `deadline` | string \| null | 최종 마감 |
| `googleCalendar` | object | Google Calendar 등록·동기화 상태 |

### 일정 생성 이름 규칙

확정된 기간·최종 마감 항목의 일정 이름은 사용자가 수정한 확정값 `text` → AI `title` → 확정값의 `text` → `sourceValue` 순서로 선택합니다. AI `title`이 없는 기존 분석 항목은 기존 fallback 규칙을 적용합니다.

`googleCalendar` 객체는 다음 필드를 포함한다.

| 필드 | 타입 | 설명 |
|---|---|---|
| `registered` | boolean | Google Calendar 외부 이벤트 매핑 존재 여부 |
| `status` | string \| null | 최근 동기화 결과 (`SUCCEEDED`, `FAILED`). 미등록이면 `null` |
| `syncedAt` | string \| null | 최근 동기화 시각. 미등록이면 `null` |

- `PERIOD`는 `startDate`·`endDate`를, `DEADLINE`은 `deadline`을 채움.
- 날짜 형식 (확정: timestamp + `all_day`): `all_day=true`면 `"2026-11-10"`, 시각이 있으면 `"2026-11-10T18:00:00+09:00"`. AI의 `exact_datetime`, 시각 있는 `date_range`는 시각을 그대로 보존.

[v2 보충] 날짜 유형별 생성 규칙 (원천: 확정된 `periods`, `finalDeadlines`)

| `dateType` | 처리 | 저장 값 |
|---|---|---|
| `exact_date`, `exact_datetime`, `time_unspecified` | 생성 | 기간은 `startDate`·`endDate`, 마감은 `deadline` |
| `date_range` | 생성 | 기간은 `startDate`·`endDate`, 마감은 `endIso`를 `deadline`으로 |
| `open_ended` | 일자까지 확정된 경우만 생성 | 아는 날짜만 저장, 연·월까지만 있으면 제외 |
| `ongoing`, `first_come_first_served`, `ambiguous`, `conflict`, `relative_deadline` | 제외 | 사용자가 날짜를 수정하고 재확정하면 생성 가능 |

### POST /api/schedules — 일정 생성
- 분석 작업에 속한 항목 중 **사용자가 확정한 항목**으로 일정 생성. 수정했다면 최종 확정값 사용.
- 저장된 확정 항목을 조회하며 **AI를 다시 호출하지 않음**.
- 고정 날짜가 없는 항목은 제외하고 `skippedItems`로 반환 (노션에서 추가된 필드).
- 같은 원본 항목으로 이미 생성된 일정은 중복 생성하지 않고 기존 일정을 반환. **기존 일정을 수정하지 않음.**
- [v2 보충] 분석 작업 1개당 일정 생성은 한 번 (ERD `analysis_jobs.schedules_generated_at`).

```json
{ "jobId": 123 }
```

응답: 새로 만들면 `201`, 기존 결과면 `200`

```json
{
  "items": [
    {
      "scheduleId": 31, "jobId": 123, "sourceItemId": 11,
      "type": "DEADLINE", "name": "서류 제출 마감",
      "startDate": null, "endDate": null, "deadline": "2026-11-10"
    },
    {
      "scheduleId": 32, "jobId": 123, "sourceItemId": 12,
      "type": "PERIOD", "name": "지원사업 신청",
      "startDate": "2026-11-01", "endDate": "2026-11-10", "deadline": null
    }
  ],
  "skippedItems": [
    { "sourceItemId": 13, "reason": "NO_FIXED_DATE" }
  ]
}
```

| 상태 | 코드 | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | `jobId` 누락, 빈 문자열 또는 잘못된 요청 형식 |
| 401 | `UNAUTHENTICATED` | 미로그인 |
| 404 | `NOT_FOUND` | 없거나 다른 사용자의 작업 |
| 409 | `NO_CONFIRMED_ITEMS` | 일정으로 만들 확정 항목 없음 |

- 일정 이름(`name`) 결정 규칙은 노션·v2 모두에 없음 → 구현 전에 정해야 함 (체크리스트처럼 수정값 → 원문 순서가 자연스러움).
- `requiredActions`의 `dueDate`를 일정으로 만들지는 백엔드 **[협의]** 항목.

### GET /api/schedules — 일정 목록

| 위치 | 이름 | 필수 | 타입 | 설명 |
|---|---|---|---|---|
| Query | `from` | 선택 | string | 조회 시작일 `YYYY-MM-DD` |
| Query | `to` | 선택 | string | 조회 종료일 `YYYY-MM-DD` |

- 응답 `200`: `{ "items": [일정 객체...] }` (페이지 정보 없음). 오류 `400`, `401`.
- 범위 판단 기준은 명시 없음. ERD 인덱스가 (`user_id`, `deadline_at`), (`user_id`, `start_at`)이므로 두 값 모두로 거르는 것으로 보임.
- 삭제 표시된 일정은 제외.

### PATCH /api/schedules/{scheduleId} — 일정 수정

| 위치 | 이름 | 필수 | 타입 | 설명 |
|---|---|---|---|---|
| Path | `scheduleId` | 필수 | integer | |
| Body | `name` | 선택 | string | 이름 |
| Body | `deadline` | 선택 | string | 마감 날짜 또는 시각 |

```json
{ "name": "서류 제출 마감", "deadline": "2026-11-12" }
```

- 응답 `200`: 변경된 일정 객체.

| 상태 | 코드 | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 입력값 오류 |
| 400 | `INVALID_DATE_RANGE` | 종료일이 시작일보다 빠름 |
| 401 | `UNAUTHENTICATED` | 미로그인 |
| 404 | `NOT_FOUND` | 없거나 다른 사용자의 일정 |

> **[노션 모순]** 요청 필드는 `name`, `deadline`뿐인데 `INVALID_DATE_RANGE` 오류가 있습니다. `PERIOD` 일정을 고치려면 `startDate`, `endDate`도 받아야 하므로 이 두 필드를 추가할지 정해야 합니다.

### DELETE /api/schedules/{scheduleId} — 일정 삭제
- 응답 `204`. 오류 `401`, `404`.
- ERD: 행을 지우지 않고 `deleted_at` 기록. 재확정해도 다시 제안하지 않음.

---

## 7. 외부 캘린더 연동 API

Google(P1)과 톡캘린더(Kakao, P3)는 **경로의 제공자 이름만 다르고 규칙·요청·응답이 같습니다.** 아래에서 `{provider}`는 `google-calendar` 또는 `kakao-calendar`, 응답의 `provider` 값은 `google` 또는 `kakao`입니다.

| 우선순위 | 메서드 | 경로 | 기능 |
|---|---|---|---|
| P1 / P3 | GET | `/api/integrations/{provider}` | 연결 상태 조회 |
| P1 / P3 | GET | `/api/integrations/{provider}/authorize` | 연결 시작 |
| P1 / P3 | GET | `/api/integrations/{provider}/callback` | 연결 콜백 |
| P1 / P3 | DELETE | `/api/integrations/{provider}` | 연결 해제 |
| P1 / P3 | POST | `/api/schedules/{scheduleId}/exports/{provider}` | 일정 등록·변경 반영 |

- 10개 모두 노션 명세 상태 "협의 필요", 로그인 필요. "기능명세를 바탕으로 보완한 설계안이며 구현 완료를 뜻하지 않습니다."
- 모든 페이지에 공통 오류 `400 INVALID_REQUEST`, `401 UNAUTHENTICATED`, `404 NOT_FOUND`, `500 INTERNAL_ERROR`가 붙어 있음.
- ERD 연관: `external_calendar_connections`, `external_calendar_events` (P1 테이블, 칼럼은 전체 ERD 설계안 `zette-erd.md` 참고).
- Kakao 톡캘린더도 P1 외부 캘린더 테이블을 그대로 사용 (ERD).

### GET /api/integrations/{provider} — 연결 상태 조회

```json
{
  "provider": "google",
  "status": "CONNECTED",
  "connectedAt": "2026-11-03T10:00:00+09:00",
  "reauthRequired": false
}
```

- `status`: `CONNECTED`, `DISCONNECTED`, `REAUTH_REQUIRED`, `UNAVAILABLE`. 미지원 상태는 `UNAVAILABLE`.
- 토큰·문서 내용은 반환하지 않음.

### GET /api/integrations/{provider}/authorize — 연결 시작
- `302` → 제공자 권한 동의 화면.
- 로그인 세션과 OAuth `state`를 연결하고, 일정 등록에 필요한 **최소 권한**만 요청. 권한 확장에 대한 사용자 동의를 받음.
- 제공자 scope·서비스 이용 조건·지원 API는 **구현 전 공식 문서로 검증**해야 함 (노션 명시).

### GET /api/integrations/{provider}/callback — 연결 콜백

| 위치 | 이름 | 필수 | 타입 | 설명 |
|---|---|---|---|---|
| Query | `code` | 조건부 | string | 성공 시 인가 코드 |
| Query | `state` | 필수 | string | 일회성 검증 값 |

- `302` → `/settings/integrations?result=connected`. 실패 시 이동 주소는 명시 없음 (`result=failed` 같은 값을 정해야 함).
- `state` 검증과 토큰 교환 후 연결 정보 저장. 거절·만료·철회는 연결하지 않고 재인증 안내. **토큰은 프론트에 반환하지 않음.**

### DELETE /api/integrations/{provider} — 연결 해제
- `204`. 이미 연결이 없어도 `204` (멱등).
- 저장된 제공자 토큰 삭제, 추가 등록 중단. **기존 내부 일정과 외부 이벤트는 유지.**
- 제공자 권한 철회 호출 실패는 비밀정보를 뺀 운영 로그로 남김.

### POST /api/schedules/{scheduleId}/exports/{provider} — 일정 등록·변경 반영

| 위치 | 이름 | 필수 | 타입 | 값 |
|---|---|---|---|---|
| Path | `scheduleId` | 필수 | integer | |
| Body | `action` | 필수 | string | `CREATE` 또는 `UPDATE` |

```json
{ "action": "CREATE" }
```

```json
{
  "scheduleId": 31,
  "provider": "google",
  "status": "SUCCEEDED",
  "externalEventId": "evt_1",
  "syncedAt": "2026-11-03T10:00:00+09:00"
}
```

| 상황 | 응답 |
|---|---|
| 새로 등록 | `201` |
| `CREATE` 재요청인데 외부 이벤트가 이미 있음 | `200`, 기존 연결 결과 반환 |
| `UPDATE`로 기존 이벤트 갱신 (사용자가 변경 반영을 확인한 뒤) | `200` |
| 일정에 날짜가 없음 | `409 NO_FIXED_DATE` |
| 재인증 필요 | `409 REAUTH_REQUIRED` |
| 제공자 장애 | `502 EXTERNAL_SERVICE_ERROR` |
| 연동 미지원 | `503 INTEGRATION_UNAVAILABLE` |

- **사용자가 명시적으로 요청할 때만** 실행 (자동 동기화 없음).
- 실패해도 내부 일정은 유지.
- 외부 이벤트 ID·연동 시각·최근 결과를 저장 (`external_calendar_events`).
- 외부 → 내부 역동기화 없음.
- `status`는 예시에 `SUCCEEDED`만 있음. 다른 값은 명시 없음.

---

## 8. 알림 API (웹 푸시, P3)

| 메서드 | 경로 | 기능 |
|---|---|---|
| POST | `/api/push-subscriptions` | 웹 푸시 구독 저장 |
| DELETE | `/api/push-subscriptions/{subscriptionId}` | 웹 푸시 구독 해제 |
| GET | `/api/notification-settings` | 웹 푸시 설정 조회 |
| PATCH | `/api/notification-settings` | 웹 푸시 설정 변경 |

- 4개 모두 P3, "협의 필요", 로그인 필요. 공통 오류 400/401/404/500 포함.
- ERD 연관 (P3): `push_subscriptions`, `notification_settings`, `notification_deliveries`, `schedules.version` 칼럼.
- 웹 푸시는 P0 내부 일정의 무알림 정책을 바꾸지 않음.

### POST /api/push-subscriptions — 구독 저장

```json
{
  "endpoint": "https://push.example.com/subscription/example",
  "keys": { "p256dh": "example_public_key", "auth": "example_auth_secret" }
}
```

```json
{ "subscriptionId": 51, "status": "ACTIVE" }
```

- 신규 `201`, 같은 구독 재등록 `200`.
- 브라우저가 만든 구독을 본인 계정에 연결. `endpoint`는 HTTPS, 길이·키 형식 검증.
- 구독 키는 민감정보: 응답·로그에 노출 금지.
- 발송 서버는 허용된 푸시 서비스만 접근, 임의 URL 접근 차단 (SSRF 방지).
- 만료된 구독은 비활성화. 발송 실패해도 내부 일정은 유지.

### DELETE /api/push-subscriptions/{subscriptionId} — 구독 해제
- `204`. 본인 구독 삭제 후 그 구독으로의 발송 중지. 다른 사용자의 구독은 `404`.
- 알림은 **동의 + 활성 구독**이 모두 있을 때만 발송.
- 알림 작업은 **일정 버전·구독·발송 시점** 기준으로 중복 방지 (`schedules.version`, `notification_deliveries`).

### GET /api/notification-settings — 설정 조회

```json
{ "enabled": false, "remindBeforeMinutes": 60 }
```

- 사용자별 설정. `enabled` 기본값 `false`.

### PATCH /api/notification-settings — 설정 변경

| 이름 | 필수 | 타입 | 규칙 |
|---|---|---|---|
| `enabled` | 선택 | boolean | `true`는 브라우저 권한·유효 구독 확인 후 설정 |
| `remindBeforeMinutes` | 선택 | number | 0~10080 정수 [설계안] |

- 보낸 필드만 변경. 응답 `200`: 변경 후 설정 (조회와 같은 구조).
- 구독이 없는데 `enabled=true`면 `409 PUSH_SUBSCRIPTION_REQUIRED`.
- 비활성화하면 그 즉시 이후 발송 중단.

---

## 9. 관리자 API (P2)

| 메서드 | 경로 | 기능 |
|---|---|---|
| GET | `/api/admin/users` | 회원 목록 조회 |
| PATCH | `/api/admin/users/{userId}` | 회원 상태 변경 |
| GET | `/api/admin/statistics` | 이용·분석 통계 조회 |

- 3개 모두 P2, "협의 필요". **관리자(`users.role = ADMIN`)만 접근, 일반 사용자는 `403 FORBIDDEN`** (이 묶음만 403 사용).
- 공통 오류 400/401/403/404/500 포함.
- 관리자 API 전까지 `users.role`은 `USER`, `users.status`는 `ACTIVE`로 저장 (ERD).
- 문서·분석·체크리스트·일정 **내용은 열람·수정 불가**.

### GET /api/admin/users — 회원 목록

| 위치 | 이름 | 필수 | 타입 | 규칙 |
|---|---|---|---|---|
| Query | `page` | 선택 | integer | 기본 0, 0 이상 |
| Query | `size` | 선택 | integer | 기본 20, 1~100 |
| Query | `status` | 선택 | string | `ACTIVE` 또는 `SUSPENDED` |
| Query | `email` | 선택 | string | 이메일 부분 검색(대소문자 구분 없음) |

```json
{
  "items": [
    { "userId": 1, "email": "user@example.com", "status": "ACTIVE", "createdAt": "2026-11-03T10:00:00+09:00" }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "statusCounts": { "active": 1, "suspended": 0 }
}
```

- 계정 ID·이메일·상태·가입 시각을 반환한다. 비밀번호 등 인증 정보와 이름은 반환하지 않는다.
- `statusCounts`는 검색·상태 필터와 무관한 전체 회원 수다.
- ERD 인덱스 `users (status, created_at)`가 이 조회용.

### PATCH /api/admin/users/{userId} — 회원 상태 변경

| 위치 | 이름 | 필수 | 타입 | 규칙 |
|---|---|---|---|---|
| Path | `userId` | 필수 | integer | |
| Body | `status` | 필수 | string | `ACTIVE` 또는 `SUSPENDED` |
| Body | `reason` | 필수 | string | 1~500자 [설계안] |

```json
{ "status": "SUSPENDED", "reason": "운영 정책 위반" }
```

```json
{ "userId": 1, "status": "SUSPENDED", "updatedAt": "2026-11-03T10:00:00+09:00" }
```

- 같은 상태로 다시 요청하면 기존 상태 반환.
- 저장 즉시 보호 기능 접근 차단, **정지 계정의 세션 폐기**. 재활성화 시 재로그인 필요.
- 관리자 권한이 해제되면 다음 요청부터 즉시 차단 (세션에 권한을 캐시하지 말 것).
- 활성 `ADMIN` 계정이 1명뿐인 경우 마지막 관리자 정지는 거부하고 `409 LAST_ADMIN_CANNOT_BE_SUSPENDED`를 반환한다. 관리자 기능 잠금을 방지하기 위한 규칙이며, 활성 관리자가 2명 이상이면 자기 자신 정지도 허용한다.
- ERD (P2): 변경 이력은 `user_status_histories` (`admin_user_id`는 관리자 계정 삭제 시 NULL).

### GET /api/admin/statistics — 이용·분석 통계

| 위치 | 이름 | 필수 | 타입 | 규칙 |
|---|---|---|---|---|
| Query | `from` | **필수** | string | `YYYY-MM-DD` |
| Query | `to` | **필수** | string | `YYYY-MM-DD`, `from` 이상, 기간 최대 366일 [설계안] |

```json
{
  "from": "2026-11-01",
  "to": "2026-11-03",
  "timezone": "Asia/Seoul",
  "usage": { "activeUserCount": 4 },
  "analysis": {
    "requestCount": 10,
    "succeededCount": 7,
    "failedCount": 2,
    "timedOutCount": 1,
    "processingCount": 0,
    "successRate": 0.7,
    "successRateDenominator": 10,
    "durationMs": { "p50": 20000, "p95": 90000 },
    "byFileType": [
      {
        "fileType": "PDF",
        "requestCount": 10,
        "succeededCount": 7,
        "failedCount": 2,
        "timedOutCount": 1,
        "processingCount": 0,
        "durationMs": { "p50": 20000, "p95": 90000 }
      }
    ],
    "daily": [
      { "date": "2026-11-01", "requestCount": 3 }
    ],
    "failureByCode": [
      { "failureCode": "OCR_FAILED", "count": 2 }
    ]
  },
  "hasData": true
}
```

| 항목 | 규칙 |
|---|---|
| 기간 | Asia/Seoul 기준 시작일 00:00 포함 ~ 종료일 다음날 00:00 미포함, **작업 생성 시각** 기준 |
| 성공률 | 분모 = 기간 내 완료된 성공+실패+시간초과. 0이면 `successRate: null` |
| 처리시간 | 성공한 작업의 생성~완료 소요시간. 실패·시간초과 작업은 제외하며, 데이터 없으면 `p50`/`p95` = null |
| 파일 유형별 처리시간 | 파일 유형별 성공한 작업의 생성~완료 소요시간. 실패·시간초과 작업은 제외하며, 데이터 없으면 `p50`/`p95` = null |
| 일별 요청 | Asia/Seoul 기준 작업 생성일별 종료+처리 중 요청 수. 기간 내 모든 날짜를 반환 |
| 실패 원인 | `analysis_stats.failure_code`에 보존된 실패 코드별 종료 건수. V12 이전에 기록된 `failure_code = null`인 레거시 행은 원인을 복원할 수 없어 이 집계에서 제외 |
| 요청·처리 중 | 따로 표시. ERD: 처리 중 수는 `analysis_jobs`에서 세고, 요청 수 = 종료 건수 + 처리 중 건수 |
| 파일 형식 | `PDF`, `IMAGE`, `HWP`, `DOCX`별로 같은 기준 |
| 활성 사용자 | 기간 내 보호 API를 사용한 고유 사용자 수 [설계안] (ERD P2 `user_daily_activities`) |
| 데이터 없음 | `200`, `hasData: false` |
| 집계 실패 | `503 STATISTICS_UNAVAILABLE`. 이전 값을 대신 반환하지 않음 |
| 개인정보 | 문서 원문·추출 내용 수집 안 함 |

- 종료 건수는 `analysis_stats`에서 셈 (FK 없는 독립 테이블, 계정·작업 삭제 후에도 남음). 계정 삭제로 취소된 분석은 넣지 않음.

---

## 10. 구현 전에 정해야 할 것

노션과 v2 양쪽에서 확정되지 않은 것만 모았습니다.

| # | 항목 | 영향 API | 출처 |
|---|---|---|---|
| 1 | ✅ **확정:** 숫자 ID 그대로 반환 | 전체 | 팀 확정 2026-12-01 |
| 2 | `PATCH /api/schedules/{id}`가 `startDate`·`endDate`를 받을지 (`INVALID_DATE_RANGE`와 모순) | 일정 수정 | 노션 모순 |
| 3 | 일정 `name` 결정 규칙 | 일정 생성 | 명시 없음 |
| 4 | 제외 항목 재확정 규칙 (API는 `409 ITEM_EXCLUDED`, ERD는 `confirmed_value` 비우기 안) | 항목 확정 | ERD 협의 |
| 5 | ✅ **구현 (2026-12-10):** 반영 대기 변경 방식 → 4장 "반영 대기 변경 규칙". `CREATE`(처음 확정한 항목 추가)는 후속 | pending-changes 2개 | v2 협의 |
| 6 | 법적 보존(`409 RETENTION_REQUIRED`)의 대상과 설정 방법 → **분석 삭제는 만들지 않기로 결정 (2026-12-09, 보관 데이터 없음)**. 계정 삭제(`DELETE /api/me`)는 담당자 확인 | 계정·분석 삭제 | ERD 협의 |
| 7 | 분석 결과 자동 삭제 기간 | 분석 목록·결과 | ERD·v2 협의 |
| 8 | 이미지는 AI 파서가 PNG/JPG/JPEG 지원. **HWPX는 현재 AI가 못 읽지만 지원 안 하기로 정한 기록은 없음** → 지원 여부 AI 팀원과 협의 필요 (그 전까지는 `415`) | 업로드, 통계 | AI 협의 |
| 9 | ~~AI 호출 방식, 근거 없는 값 처리~~ → 동기 HTTP 호출, 근거 부족은 `insufficient_evidence`로 성공 결과에 포함 (합의됨) | 분석 상태, 결과 | AI 저장소로 해결 |
| 10 | 폴링 간격(2초), 쿠키 도메인, 날짜 입력 형식 | 프론트 연동 | v2 협의 |
| 11 | 대체 서류("A 또는 B") 처리, `requiredActions.dueDate`로 일정 생성 여부 | 체크리스트·일정 생성 | v2 협의 |
| 12 | 외부 캘린더 콜백 실패 시 이동 주소 | 캘린더 콜백 | 명시 없음 |
| 13 | 체크리스트 기준을 "같은 확정 결과"가 아니라 분석 작업 기준으로 바꿔도 되는지 | 체크리스트 생성 | ERD 협의 |
| 14 | `analysis_stats`에 작업 ID를 저장하지 않는 것으로 기능명세 문구를 고칠지 | 통계 | ERD 협의 |
| 15 | ✅ **확정:** 일정 날짜는 timestamp(`start_at`/`end_at`/`deadline_at`) + `all_day` | 일정 전체 | 팀 확정 2026-12-01 |
| 16 | ✅ **확정:** `analysis_items.ai_item_id varchar` 추가. API 응답에 `aiItemId`로 내려줄지는 프론트와 확인 필요 (`dependencyItemIds`를 화면에서 연결하려면 필요) | 결과 조회 | 팀 확정 2026-12-01 |
| 17 | ✅ **확정:** `field_type` = `ELIGIBILITY_CONDITION`, `PERIOD`, `FINAL_DEADLINE`, `REQUIRED_DOCUMENT`, `APPLICATION_METHOD`, `REQUIRED_ACTION` | 결과·체크리스트 | 팀 확정 2026-12-01 |
