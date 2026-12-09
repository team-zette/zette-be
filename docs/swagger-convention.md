# Swagger 컨벤션

2026년 11월 3일자 「Zette 프론트↔백엔드 API 명세 (P0 v2)」를 기준으로 작성한 개발 가이드입니다. 아래 경로와 응답 예시는 프론트 협의용 초안입니다. Swagger 작성 방식은 백엔드에 OpenAPI 도구를 도입할 때 적용할 제안입니다. [](https://github.com/MoodTail/MoodTail-Backend/blob/dev/docs/swagger-convention.md)

## API 경계

- 프론트 API는 P0 v2의 경로, 상태 코드, 필드 이름을 기준으로 협의합니다. `/api`와 페이지 번호 시작값은 아직 협의 중입니다.
- P0 v2의 응답 예시는 성공 데이터를 직접 반환하고, 공통 HTTP 오류에는 `{ "code": "...", "message": "..." }`를 사용합니다. 목록의 페이지 필드는 해당 엔드포인트 명세를 따릅니다. 공통 래퍼 도입은 프론트와 별도로 합의합니다.
- 프론트 JSON의 필드명은 `camelCase`를 사용합니다. AI 전송 모델의 `snake_case`와 프론트 필드 간 매핑은 백엔드에서 담당합니다. 상태값의 대소문자와 AI에서 유지하는 코드값은 필드별 명세에 맞춥니다.
- 달력 날짜와 시각을 구분합니다. 날짜 예시는 `2026-11-10`, 시각 예시는 오프셋을 포함한 `2026-11-10T10:00:00+09:00`입니다. 원문에 시간이 없거나 날짜가 모호한 경우에는 원문과 정규화 상태를 함께 표현합니다.
- 내부 AI `POST /api/v1/analyze`는 별도 계약으로 관리합니다. 프론트용 Swagger에서는 백엔드가 노출하는 API 범위만 다룹니다. [AI 연동 계약](https://github.com/team-zette/zette-ai/blob/423ee4d683c841863862df4441dc64e6aa87f077/docs/ai_backend_integration_contract.md)

## 경로와 응답을 문서화하는 법

| 구분 | P0 v2 예시 | 기록할 내용 |
| --- | --- | --- |
| 로그인 | `GET /api/auth/google` | `302` 응답과 리다이렉트 대상, 콜백 성공·실패 흐름 |
| Google callback | `GET /login/oauth2/code/google` | Google Console redirect URI, 성공 시 세션 발급, 실패 시 `/login?error=GOOGLE_AUTH_FAILED` |
| 업로드 | `POST /api/analysis-jobs` | `multipart/form-data`, 단일 `file`, 접수 `202`, 크기·형식·혼잡 오류 |
| 상태 조회 | `GET /api/analysis-jobs/{jobId}` | 소유자만 조회, `200` 본문에 작업 상태와 실패 정보, 미인증·미존재 오류 |
| 결과 확정 | `POST /api/analysis-jobs/{jobId}/confirm` | 선택한 항목 ID, 제외·값 없음 등 `409` 조건 |
| 체크리스트 생성 | `POST /api/checklists` | 새 목록은 `201`, 기존 목록 재요청은 `200` |
| 로그아웃 | `POST /api/auth/logout` | 인증 요구, 성공 `204`와 빈 본문 |

업로드 접수 응답 예시입니다. 작업 결과는 상태·결과 조회에서 문서화합니다.

```json
{
  "jobId": "job_123",
  "status": "PROCESSING",
  "fileName": "sample-notice.pdf",
  "createdAt": "2026-11-10T10:00:00+09:00"
}
```

백엔드 대기 한도 초과 예시입니다. HTTP 상태는 `503`입니다. P0 v2는 `Retry-After` 헤더를 포함하는 안입니다.

```json
{
  "code": "ANALYSIS_BUSY",
  "message": "분석 요청이 많습니다. 잠시 후 다시 시도해 주세요."
}
```

접수 이후 분석에 실패한 작업을 조회하면 P0 v2 기준으로 HTTP `200` 본문에서 `status: FAILED`와 `failure`를 확인합니다. HTTP 요청 오류와 작업 상태를 예시에서 구분합니다.

## Swagger 도입 시 작성 방식

- Spring MVC 요청 매핑과 실행 코드는 Controller에 둡니다. 도입한 라이브러리가 인터페이스 어노테이션을 반영하는 것을 확인한 뒤, 설명은 `controller/docs`의 `XxxControllerDocs` 인터페이스에 분리합니다.
- `operationId`는 API 전체에서 유일하게 유지합니다. 예시는 `createAnalysisJob`, `getAnalysisJob`, `confirmAnalysisItems`입니다. 태그는 `Auth`, `Analysis Jobs`, `Checklists`, `Schedules`처럼 사용자가 찾는 기능 단위로 나눕니다.
- DTO에 필드 의미, 필수 여부, `null` 허용 여부, 범위와 예시를 기록합니다. `PATCH`에서 필드 생략과 명시적 `null`이 다르면 각각 설명합니다. P0 v2에서 `editedValue: null`은 수정값 취소를 뜻합니다.
- P0 v2의 인증은 HttpOnly 세션 쿠키를 전제로 합니다. 도구 설정에는 구현에서 확정한 쿠키 이름을 사용하고 로그인 공개 경로와 세션 필요 경로를 구분합니다. 로그인 리다이렉트·쿠키, `401`, 소유권 위반 시 P0 v2의 `404`를 함께 확인합니다.
- Google OAuth 로그인 시작과 callback은 Swagger `Try it out`보다 브라우저 페이지 이동으로 검증합니다. 로컬 redirect URI는 `http://localhost:8080/login/oauth2/code/google`입니다.
- 세션 인증은 CORS credentials와 CSRF 토큰을 함께 사용합니다. 상태 변경 요청은 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로 보내야 하며, `FRONTEND_URL` 외 origin은 허용하지 않습니다.
- 업로드는 파일 파트 이름·개수·크기 제한·허용 형식을, 응답은 실제 구현의 상태·헤더·본문을 기록합니다. 예시는 합성 파일명과 ID를 사용합니다.
- API가 바뀌면 프론트 명세, Controller·DTO, 생성된 OpenAPI, 테스트를 같이 확인합니다. 문서 UI 주소와 활성화 환경은 도구 설정이 추가될 때 [README](../README.md)에 기록합니다.
