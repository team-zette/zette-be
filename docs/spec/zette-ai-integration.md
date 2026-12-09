# Zette 백엔드 ↔ AI 연동 정리 (구현용)

| 항목 | 내용 |
|---|---|
| 원본 | `team-zette/zette-ai` (2026-11-28 커밋 `6aa7d9f`) |
| 핵심 문서 | `docs/ai_backend_integration_contract.md` (PR #4, 2026-11-06 병합) |
| 배포 기준 계약 | 봉투 `contract_schema_version = 0.1.1`, 결과 `result_schema_version = 1.0.0` |
| 계약 0.1.2 [2026-12-09 AI 팀원과 합의] | 성공 응답에 `document_title`(최상위)과 `execution_metadata.document_statistics` 추가. 결과 1.0.0·실패 응답 구조는 그대로. 백엔드는 `contract_schema_version`을 검사하지 않고 모르는 필드는 무시 |
| 배포 기준 스키마 | `docs/schemas/legacy/analysis_success-0.1.1.schema.json`, `analysis_failure-0.1.1.schema.json`, `evaluation/schemas/answer_key.schema.json` (결과 필드) |
| 쓰면 안 되는 것 | `docs/schemas/analysis_*.schema.json`, `success_result_contract.md` 등은 아직 배포 전인 `0.2.0`/`1.1.0` 새 계약. 레거시 응답 검증에 쓰지 않음 |
| 짝 문서 | `zette-api-spec.md` 3~4장, `zette-erd-p0-spec.md` |

> **[2026-12-09 갱신]** AI 팀원이 FastAPI 서버(`POST /api/v1/analyze`, zette-ai PR #14)를 만들었고, 백엔드에 실제 호출 클라이언트(`HttpAiAnalysisClient`)를 추가했습니다. 설정 `zette.ai.mode`(`.env`의 `ZETTE_AI_MODE`)로 고르며 기본값은 `local` 프로필이면 목업(`mock`), 그 밖의 프로필이면 실제 서버(`http`)입니다 (목업은 `local`에서만 뜸). 실제 서버를 쓰려면 `ZETTE_AI_MODE=http`, `AI_SERVER_URL=http://127.0.0.1:8001`로 두고 AI 서버를 먼저 켭니다 (AI 쪽 `GEMINI_API_KEY`, Tesseract 필요, 호출마다 Gemini 사용량 발생). PR #14는 아직 계약 0.1.1이라 `document_title`·`document_statistics`가 오지 않으며, 그동안 제목과 통계는 null로 저장됩니다.
>
> (이전 기록) AI 저장소에는 HTTP 서버가 아직 없습니다. 분석 진입점 함수(`ai.analysis_execution.execute_document_analysis`)만 있고 `/api/v1/analyze`는 구현 전입니다. 통합 스키마(외부 `$ref` 해소본)도 아직 제공되지 않았습니다. → 백엔드는 **목업 AI 서버**로 먼저 개발해야 합니다 (계약서 9장도 같은 방침).

---

## 1. 호출 방법

| 항목 | 내용 |
|---|---|
| 메서드·경로 | `POST /api/v1/analyze` (AI 서버, 내부 전용) |
| 형식 | `multipart/form-data`, 응답은 JSON |
| 주소 | 같은 서버의 `127.0.0.1:8001` (AI 연동 가이드 기준, `AI_SERVER_URL`로 변경). 외부 공개 금지, Bearer 인증 없음 |
| 방식 | 동기 호출. 백엔드는 `@Async` + 제한된 스레드 풀(초기 동시 1~2건)에서 호출 |

### 요청 파트

| 파트 | 내용 |
|---|---|
| `file` | 원본 문서. `filename`에 **원본 파일명** 필수 (임시 파일명 아님). 없으면 AI가 HTTP 400 |
| `metadata` | JSON 파트 (아래) |

```json
{
  "analysis_job_id": "123",
  "attempt_id": "456",
  "requested_at": "2026-11-03T09:00:00+09:00",
  "result_schema_version": "1.0.0",
  "language": "ko",
  "timezone": "Asia/Seoul",
  "deadline_at": "2026-11-03T09:03:00+09:00"
}
```

| 필드 | 규칙 |
|---|---|
| `analysis_job_id` | 필수, **문자열**. `analysis_jobs.id` 숫자를 문자열로 바꿔 보냄 (AI 스키마가 string) |
| `attempt_id` | 필수, **문자열**. `analysis_attempts.id`를 문자열로 (재시도마다 새로 발급) |
| `deadline_at` | 필수. 시간대 포함 ISO 8601 절대 마감. **재시도에도 같은 값** (`analysis_jobs.deadline_at`) |
| `result_schema_version` | `"1.0.0"` 고정 (`analysis_attempts.result_schema_version`에 저장) |
| `language` / `timezone` | 생략 시 `ko` / `Asia/Seoul` |
| `requested_at` | 형식 세부 미결 |

- 필드별 필수·null 규칙과, 지원하지 않는 버전을 400으로 거절할지는 **미결**.
- `deadline_at`이 이미 지났으면 AI는 분석을 시작하지 않고 `EXECUTION_TIMEOUT` 실패 JSON을 돌려줌.

---

## 2. 응답 구분

| AI 응답 | HTTP | 백엔드 처리 |
|---|---|---|
| 성공 JSON (`status: "success"`) | 200 | 스키마 검증 + 작업 상태 확인 후 저장 |
| 실패 JSON (`status: "failure"`) | **200** | 실패 코드로 바꿔 저장, 재시도 여부 결정 |
| 요청 거부 (`{ code, message }`, 예 `REQUEST_REJECTED`) | 4xx | 연동 오류. [2026-12-09 구현, 12-10 수정] HTTP 400이고 본문 `code`가 `REQUEST_REJECTED`일 때만 `REQUEST_REJECTED` → 사용자 실패 코드 `INVALID_DOCUMENT` + 다른 파일로 다시 업로드 안내 (AI는 확장자와 실제 파일 형식이 다르면 400을 줌. 백엔드 업로드 검사는 확장자만 봄). 코드가 다르거나 읽을 수 없는 400, 500 `INTERNAL_ERROR`, 그 밖의 상태는 `CALL_FAILED`. **미결:** AI는 metadata 오류 등 모든 400에 같은 `REQUEST_REJECTED`를 쓰므로 파일 문제만 따로 구분하는 코드를 AI에 요청함 (생기면 그 코드만 `INVALID_DOCUMENT`로 좁힘) |
| 연결 끊김, 응답 없음, JSON이 아님, 5xx | — | 연동 오류 (`analysis_attempts.integration_error_code`) |
| AI 자체 과부하 | 미정 | 상태코드·형식 미결 |

- **HTTP 200이어도 `status`를 봐야 합니다.** 실패도 200으로 옵니다.
- 백엔드 대기열 초과는 백엔드가 사용자에게 `503 ANALYSIS_BUSY` (AI와 무관).

---

## 3. 성공 응답 (0.1.1 / 1.0.0)

최상위 필수: `contract_schema_version`, `result_schema_version`, `status`, `request_context`, `file`, `analysis_result`, `execution_metadata`. 모든 객체가 `additionalProperties: false`.

| 경로 | 내용 | 저장 위치 |
|---|---|---|
| `request_context.analysis_job_id` / `attempt_id` | 요청한 값 그대로 돌아옴. **보낸 값과 다르면 버림** | 대조용 |
| `request_context.ai_execution_id` | 동기 호출이라 `null` | — |
| `file.original_filename` | 원본 파일명 | — |
| `file.detected_file_type` | `pdf`, `docx`, `hwp`, `image` | `analysis_jobs.file_type` 대문자 (`PDF` 등) |
| `file.sha256` 등 | 파일 해시·MIME | 저장 안 함 (ERD에 칼럼 없음) |
| `analysis_result.fields` | 6개 결과 배열 (4장) | `analysis_items` |
| `document_title` [0.1.2] | 공고 제목. string \| null, 최대 255자, 못 찾으면 null | `analysis_jobs.title` (앞뒤 공백 제거, 255자 넘으면 자름, 빈 값은 null) |
| `execution_metadata.document_statistics` [0.1.2] | `page_count`, `table_count`, `paragraph_count`, `ocr_page_count`. 네 필드 모두 포함, 0 이상 정수 또는 null (셀 수 없는 형식) | `analysis_jobs` 같은 이름 칼럼 (음수는 null로 저장) |
| `execution_metadata` | `analysis_version`, `gemini_model_id`, `preprocessing_version`, `input_tokens`, `total_duration_ms`, `stage_durations`, `started_at`, `completed_at`, `inference_call_count`, `usage_status` | `analysis_attempts` 같은 이름 칼럼. `inference_call_count`, `usage_status`는 칼럼 없음 |

`stage_durations`는 `input_validation`, `parsing`, `ocr`, `preprocessing`, `inference`, `output_validation` 각각 `{ status: completed|skipped, duration_ms }`.

---

## 4. 결과 필드 (`analysis_result.fields`, 1.0.0)

6개 배열 모두 필수이며 **각각 1개 이상**.

| AI 필드 | AI `item_id` 형식 | API 필드 (camelCase) | `field_type` (팀 확정) |
|---|---|---|---|
| `eligibility_conditions` | `EL-001` | `eligibilityConditions` | `ELIGIBILITY_CONDITION` |
| `periods` | `PER-001` | `periods` | `PERIOD` |
| `final_deadlines` | `DL-001` | `finalDeadlines` | `FINAL_DEADLINE` |
| `required_documents` | `DOC-001` | `requiredDocuments` | `REQUIRED_DOCUMENT` (노션 예시와 일치) |
| `application_methods` | `MET-001` | `applicationMethods` | `APPLICATION_METHOD` |
| `required_actions` | `ACT-001` | `requiredActions` | `REQUIRED_ACTION` |

### 4.1 공통 항목 필드

| AI 필드 | 값 | API·DB 변환 |
|---|---|---|
| `item_id` | `EL-001` 등 | 백엔드가 자체 `itemId` 발급. **AI ID도 저장 필요** (4.4 참고) |
| `item_status` | `present`, `not_found`, `insufficient_evidence`, `not_applicable` | 대문자로 (`PRESENT` 등) |
| `source_value` | string \| null | 그대로 |
| `evidence_quote` | string \| null | 그대로 |
| `source_location` | 객체 (snake_case 키) | camelCase 키로 변환 |
| `review_required` | boolean | 그대로 |
| `review_reasons` | `ambiguous_source`, `conflicting_source`, `missing_context`, `date_incomplete`, `normalization_uncertain`, `evidence_insufficient`, `cross_document_dependency`, `exception_complex`, `other` | **값은 원본 유지** (소문자) |
| `review_note` | string \| null | 그대로 |
| `normalized_value` | 필드별 객체 \| null | 키만 camelCase로 |

상태별 규칙 (스키마가 강제):

| `item_status` | `source_value`·`evidence_quote` | `normalized_value` | 위치 |
|---|---|---|---|
| `present` | 필수 | 필수 | 자유 |
| `insufficient_evidence` | 필수 | null | `review_required = true` |
| `not_found` | null | null | `locator_type = document_scope` |
| `not_applicable` | null | null | `document_scope` + `location_note` 필수 |

- `review_required=true`면 `review_reasons` 1개 이상, `review_note` 필수. false면 둘 다 비어야 함.
- 날짜 항목에서 `date_type`이 `ambiguous`, `conflict`, `time_unspecified`면 `review_required=true`.
- `source_location.image_region`은 `{ x, y, width, height, unit: pixel|percent }` 또는 null.

### 4.2 `normalized_value` 필드별 구조

v2·노션 명세보다 필드가 더 많습니다. JSON 칼럼에 통째로 저장하면 되지만, 프론트에 줄 때 키 변환 목록으로 쓰세요.

| 결과 필드 | 키 |
|---|---|
| 신청 조건 | `subject`, `attribute`, `comparator`(`equals`, `not_equals`, `at_least`, `at_most`, `between`, `in`, `not_in`, `required`, `prohibited`, `other`, `unknown`), `value`, `unit`, `condition`, `exceptions[]` |
| 기간·마감 | `date_type`, `start_iso`, `end_iso`, `timezone`, `precision`(`minute`, `date`, `month`, `year`, `unknown`), `conflict_values[]`, `notes`, + 선택 `relative_to_event`, `offset_value`, `offset_unit`(`day`, `week`, `month`, `business_day`), `boundary`(`within`, `before`, `after`, `on`) |
| 제출 서류 | `name`, `requiredness`(`required`, `conditional`, `optional`, `unknown`), `condition`, `alternative_group_id`, `accepted_formats[]`, `preferred_format`, `document_medium[]`, `issuer`, `recency_requirement`, + 대체 서류용 `alternative_set_operator`, `alternative_bundle_id`, `bundle_operator`, `alternative_clause_id`, `clause_operator` |
| 신청 방법 | `channel`(`online`, `visit`, `mail`, `email`, `fax`, `mobile_app`, `other`, `unknown`), `endpoint`, `actor`, `prohibited_channels[]`, `notes` |
| 해야 할 일 | `action`, `actor`, `timing_relation`(`before_application`, `during_application`, `after_submission`, `after_selection`, `recurring`, `conditional`, `unknown`), `due_date`(기간·마감과 같은 날짜 객체 또는 null), `mandatory`, `condition`, `dependency_item_ids[]`, `notes` |

### 4.3 날짜 값 (`date_type`별)

| `date_type` | `start_iso` / `end_iso` | `precision` | 일정 생성 (API 명세 6장) |
|---|---|---|---|
| `exact_date` | 날짜 | `date` | 생성 |
| `exact_datetime` | **날짜+시각** (`date-time`) | `minute` | 생성 |
| `time_unspecified` | 날짜 | `date` | 생성 |
| `date_range` | 날짜 **또는 날짜+시각** | | 생성 |
| `open_ended` | 둘 중 하나만 값 | | 일자까지 있으면 생성 |
| `ongoing`, `first_come_first_served` | 시작만 있을 수 있음, 끝은 null | | 제외 |
| `ambiguous`, `conflict`, `relative_deadline` | 둘 다 null | | 제외 |

### 4.4 AI 쪽을 읽고 새로 알게 된 문제

| # | 내용 | 영향 |
|---|---|---|
| 1 | AI는 마감을 **시각까지** 줌 (`exact_datetime`, `date_range`). 노션 ERD는 일정 날짜를 `date`로 바꿔서 시각이 사라짐 | ✅ 팀 확정: timestamp + `all_day` |
| 2 | `required_actions.dependency_item_ids`가 AI `item_id`(`DOC-001` 등)를 가리킴. ERD `analysis_items`에는 AI 항목 ID 칼럼이 없음 | ✅ 팀 확정: `analysis_items.ai_item_id varchar` 추가 |
| 3 | 대체 서류 구조가 v2 설명(`alternativeGroupId` 하나)보다 훨씬 복잡함 (그룹·묶음·조항 연산자) | 체크리스트 "A 또는 B" 처리 [협의]에 이 구조를 근거로 쓰면 됨 |
| 4 | `insufficient_evidence`는 성공 결과에 `review_required=true`로 담기로 이미 합의됨. 원문에 없는 값은 `OUTPUT_VALIDATION_FAILED` | API 명세 #9 "근거 없는 값 처리"는 해결됨 |
| 5 | AI 파서 지원: PDF, DOCX, HWP 5.x, PNG/JPG/JPEG(OCR). HWPX는 **현재 미지원, 지원 여부는 협의 필요** (AI 문서에도 그렇게 적혀 있음) | 업로드 API: 이미지 3종은 지원. `.hwpx`는 협의 전까지 `415` |

---

## 5. 실패 응답 (0.1.1)

최상위 필수: `contract_schema_version`, `result_schema_version`, `status: "failure"`, `request_context`, `file`, `error`, `execution_metadata`. 실패 시 `file`의 MIME·형식·해시는 null일 수 있음 (`original_filename`만 필수).

`error` 객체: `category`, `code`, `message`(500자 이하, 진단용, 사용자에게 보여주지 않음), `retryable`, `requires_reupload`, `failed_stage`.

### 백엔드 실패 코드로 변환 (API 명세 3장 `failure.code`)

| AI `category` | AI `code` | API `failure.code` | API `status` |
|---|---|---|---|
| `input_validation` | `INPUT_VALIDATION_FAILED` | `INVALID_DOCUMENT` | `FAILED` |
| `parsing` | `PARSING_FAILED` | `DOCUMENT_UNREADABLE` | `FAILED` |
| `ocr` | `OCR_FAILED` | `OCR_FAILED` | `FAILED` |
| `inference` | `INFERENCE_FAILED` | `ANALYSIS_FAILED` | `FAILED` |
| `output_validation` | `OUTPUT_VALIDATION_FAILED` | `ANALYSIS_FAILED` | `FAILED` |
| `internal` | `INTERNAL_ERROR` | `ANALYSIS_FAILED` | `FAILED` |
| `timeout` | `EXECUTION_TIMEOUT` | `ANALYSIS_TIMED_OUT` | `TIMED_OUT` |
| (연동 오류, 저장 실패) | — | `ANALYSIS_FAILED` | `FAILED` |
| (백엔드 3분 초과) | — | `ANALYSIS_TIMED_OUT` | `TIMED_OUT` |

| AI `requires_reupload` | API `reuploadGuide` |
|---|---|
| `true` | `USE_DIFFERENT_FILE` |
| `false` 또는 AI 응답 없음 | `RETRY_SAME_FILE` |

- `retryable`은 진단 정보일 뿐, 재시도 여부는 백엔드가 결정 (`analysis_attempts.retryable`에 저장).
- 저장 칼럼: `ai_error_code` ← `error.code`, `failed_stage` ← `error.failed_stage`, `requires_reupload`, `retryable`.

---

## 6. 시간초과·재시도·늦은 응답

| 규칙 | 내용 |
|---|---|
| 3분 범위 | 작업 수락 시점부터. 스레드 풀 대기, 파일 전송, AI 분석·재시도, 결과 검증·저장 **모두 포함** |
| AI 호출 타임아웃 | `deadline_at`까지 남은 시간에 맞춰 매번 계산 (저장 여유 시간은 측정 후 결정) |
| 재시도 | 같은 `analysis_job_id`·`deadline_at`, **새 `attempt_id`** (`analysis_attempts.attempt_no` 증가) |
| 늦은 응답 | 이미 `TIMED_OUT`으로 끝난 작업이나 최신이 아닌 `attempt_id`의 응답은 반영하지 않음 |
| 연결 종료 | 연결을 끊어도 AI 실행이 멈췄다고 가정하지 않음 |
| 서버 재시작 | 스케줄러가 `status=PROCESSING AND deadline_at < now`인 작업을 `TIMED_OUT` 처리 (인덱스 `(status, deadline_at)`) |

[2026-12-09 구현] 응답 대기 시간은 호출 직전에 `deadline_at - 지금`으로 정하고, 이미 지났으면 호출하지 않고 `CALL_TIMEOUT`. 연결 제한 시간은 5초(`zette.ai.connect-timeout`). 응답 본문은 로그에 남기지 않고 HTTP 상태만 기록.

미결: 오류별 재시도 횟수·간격, Gemini 내부 재시도, 취소 신호, 동시 실행 한도(측정 후), 대기열 한도.

---

## 7. 파일·보안

- 업로드 원본과 백엔드 임시 파일 삭제는 **백엔드** 책임 (성공·실패·시간초과 모두). AI가 만든 임시 파일은 AI가 정리.
- 재시도 때는 백엔드가 파일을 다시 보냄. 그래서 최종 종료 전까지 임시 파일을 지우면 안 됨.
- 원문, 추출 텍스트, 근거 인용은 일반 로그에 남기지 않음. 작업·시도 ID, 단계, 오류 유형, 소요시간만 기록.
- 예외 메시지에 파일명·경로가 섞일 수 있으니 로그 출력 전에 주의.

---

## 8. 백엔드 구현 체크리스트

1. AI 클라이언트: multipart(`file` + `metadata` JSON 파트), 남은 시간 기반 타임아웃.
2. 응답 분기: HTTP 상태 → JSON 여부 → `status` → `request_context` ID 대조.
3. 스키마 검증: 레거시 0.1.1 스키마 + `answer_key.schema.json`(1.0.0)을 함께 로드해 `$ref` 해소 (통합 스키마가 나오면 교체). Java라면 `networknt/json-schema-validator`가 draft 2020-12 지원.
4. 변환: snake_case → camelCase(키만), 상태값 대문자화, `field_type` 코드 부여, `sort_order`는 배열 순서.
5. 저장: `analysis_items` 행 생성 (+ `ai_item_id`), `analysis_attempts` 메타데이터, `analysis_jobs` 상태·완료 시각, 종료 시 `analysis_stats` 1행.
6. 실패 변환 표(5장) 적용.
7. 목업 AI 서버: `docs/examples/`의 예시 JSON은 **새 0.2.0 계약용**이라 그대로 쓰면 안 됨. 레거시 스키마에 맞춰 성공·실패·지연·비JSON 응답을 돌려주는 목업을 직접 만들어야 함.
