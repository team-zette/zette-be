# Zette ERD P0 (구현용 정리본)

| 항목 | 내용 |
|---|---|
| 원본 | 노션 「📔 ERD-P0버전」, 2026-11-29 기준 (원문 수정일 2026-11-05, 상태 "협의용 초안") |
| 팀 확정 반영 | 2026-12-01: 숫자 ID, 일정 timestamp + `all_day`, `analysis_items.ai_item_id` 추가, `field_type` 코드값. **노션에는 반영하지 않았으므로 노션과 다른 곳이 있음** |
| 테이블 칼럼 출처 | 노션 표 11개(테이블 10개 + 「API별 사용 테이블」) 기준 (2026-11-30 확인) |
| FK 삭제 규칙 출처 | 11/5 ERD DBML 초안의 `Ref` (노션 페이지에는 없음, 이 폴더의 `zette-erd-p0.dbml`에도 반영) **[DBML 보충]** |
| 짝 문서 | `zette-api-spec.md` |
| 범위 | P0 테이블 9개 + `analysis_stats` |
| DB | 미정. JSON 타입이 있는 RDS 엔진 기준 (MySQL 8 / PostgreSQL 모두 가능) |
| 세션 | Spring Session JDBC 프레임워크 테이블을 쓰는 전제로 ERD에서 제외 |

`analysis_stats`는 나중에 만들면 그 전 기록을 남길 수 없어 P0와 함께 만듭니다. 조회 API는 P2에 구현합니다.

---

## 1. 관계도

```mermaid
erDiagram
    users ||--o{ user_oauth_accounts : "로그인 수단"
    users ||--o{ analysis_jobs : "소유"
    users ||--o{ checklists : "소유"
    users ||--o{ schedules : "소유"
    analysis_jobs ||--|{ analysis_attempts : "실행 시도"
    analysis_jobs ||--o{ analysis_items : "추출 항목"
    analysis_jobs ||--o{ pending_changes : "반영 대기"
    analysis_jobs ||--o| checklists : "작업당 1개"
    analysis_jobs ||--o{ schedules : "일정 생성"
    checklists ||--o{ checklist_items : "포함"
    analysis_items ||--o| checklist_items : "항목 생성"
    analysis_items ||--o| schedules : "일정 생성"
    analysis_items ||--o{ pending_changes : "변경 원인"
    checklist_items |o--o{ pending_changes : "변경 대상"
    schedules |o--o{ pending_changes : "변경 대상"
```

`analysis_stats`는 삭제 후에도 통계가 남도록 FK 없이 독립되어 있어 관계선이 없습니다.

### FK와 삭제 동작 [DBML 보충]

| FK | 참조 | 관계 | ON DELETE |
|---|---|---|---|
| `user_oauth_accounts.user_id` | `users.id` | N:1 | CASCADE |
| `analysis_jobs.user_id` | `users.id` | N:1 | CASCADE |
| `checklists.user_id` | `users.id` | N:1 | CASCADE |
| `schedules.user_id` | `users.id` | N:1 | CASCADE |
| `analysis_attempts.job_id` | `analysis_jobs.id` | N:1 | CASCADE |
| `analysis_items.job_id` | `analysis_jobs.id` | N:1 | CASCADE |
| `pending_changes.job_id` | `analysis_jobs.id` | N:1 | CASCADE |
| `checklists.job_id` | `analysis_jobs.id` | 1:1 (UNIQUE) | CASCADE |
| `schedules.job_id` | `analysis_jobs.id` | N:1 | CASCADE |
| `checklist_items.checklist_id` | `checklists.id` | N:1 | CASCADE |
| `checklist_items.source_item_id` | `analysis_items.id` | 1:1 (UNIQUE) | CASCADE |
| `schedules.source_item_id` | `analysis_items.id` | 1:1 (UNIQUE) | CASCADE |
| `pending_changes.source_item_id` | `analysis_items.id` | N:1 | CASCADE |
| `pending_changes.checklist_item_id` | `checklist_items.id` | N:1 | CASCADE |
| `pending_changes.schedule_id` | `schedules.id` | N:1 | CASCADE |

- 모두 CASCADE라서 `DELETE /api/me`, `DELETE /api/analysis-jobs/{jobId}`는 부모 행 하나를 지우면 하위 행이 따라 지워집니다.
- `analysis_items`는 `analysis_jobs`와 `checklist_items`/`schedules` 양쪽 경로로 지워지므로 MySQL에서는 다중 CASCADE 경로가 문제되지 않지만, SQL Server 등에서는 막힐 수 있습니다.

---

## 2. 테이블

### users

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 사용자 ID |
| `email` | varchar | NULL 가능 | 중복 허용, 이메일만으로 계정을 합치지 않음 |
| `name` | varchar | NULL 가능 | 이름 |
| `role` | varchar | NOT NULL | `USER`, `ADMIN` |
| `status` | varchar | NOT NULL | `ACTIVE`, `SUSPENDED` |
| `created_at` | timestamp | NOT NULL | 가입 시각 |
| `updated_at` | timestamp | NOT NULL | 수정 시각 |

인덱스: (`status`, `created_at`)

### user_oauth_accounts

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 연결 ID |
| `user_id` | bigint | FK, NOT NULL | 사용자 |
| `provider` | varchar | NOT NULL | `GOOGLE`, `KAKAO` |
| `provider_user_id` | varchar | NOT NULL | 제공자의 사용자 식별자 |
| `created_at` | timestamp | NOT NULL | 연결 시각 |

유니크: (`provider`, `provider_user_id`)

### analysis_jobs

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 분석 작업 ID |
| `user_id` | bigint | FK, NOT NULL | 소유자 |
| `file_name` | varchar | NOT NULL | 원본 파일명, 파일 삭제 후에도 유지 |
| `file_type` | varchar | NOT NULL | `PDF`, `IMAGE`, `HWP`, `DOCX` |
| `status` | varchar | NOT NULL | `PROCESSING`, `SUCCEEDED`, `FAILED`, `TIMED_OUT` |
| `failure_code` | varchar | NULL 가능 | 프론트에 보여줄 실패 코드, 문구는 코드별로 백엔드에서 결정 |
| `reupload_guide` | varchar | NULL 가능 | `USE_DIFFERENT_FILE`, `RETRY_SAME_FILE` |
| `schedules_generated_at` | timestamp | NULL 가능 | 일정 최초 생성 시각, 재생성 방지 |
| `created_at` | timestamp | NOT NULL | 작업 접수 시각, 3분 제한 시작 |
| `deadline_at` | timestamp | NOT NULL | 분석 마감시각, 재시도에도 동일 |
| `completed_at` | timestamp | NULL 가능 | 작업 종료 시각 |
| `title` | varchar(255) | NULL 가능 | 공고 제목. AI `document_title`, 못 찾으면 null [V7, 2026-12-09] |
| `page_count` | int | NULL 가능 | 문서 페이지 수 [V7] |
| `table_count` | int | NULL 가능 | 인식한 표 수 [V7] |
| `paragraph_count` | int | NULL 가능 | 분석한 문단 수 [V7] |
| `ocr_page_count` | int | NULL 가능 | OCR 처리한 페이지 수 [V7] |

인덱스: (`user_id`, `created_at`), (`status`, `deadline_at`)

### analysis_attempts

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | AI에 보내는 시도 ID |
| `job_id` | bigint | FK, NOT NULL | 분석 작업 |
| `attempt_no` | int | NOT NULL | 시도 순번 |
| `status` | varchar | NOT NULL | `RUNNING`, `SUCCEEDED`, `FAILED`, `TIMED_OUT` |
| `result_schema_version` | varchar | NOT NULL | 요청한 결과 스키마 버전 |
| `ai_error_code` | varchar | NULL 가능 | AI 오류 코드 |
| `integration_error_code` | varchar | NULL 가능 | 연결 끊김, 비JSON 응답, AI 요청 거부 등 연동 오류 코드 |
| `retryable` | boolean | NULL 가능 | AI의 재시도 가능 진단 |
| `requires_reupload` | boolean | NULL 가능 | AI의 재업로드 필요 진단 |
| `failed_stage` | varchar | NULL 가능 | 실패 단계 |
| `analysis_version` | varchar | NULL 가능 | 분석 버전 |
| `gemini_model_id` | varchar | NULL 가능 | Gemini 모델 ID |
| `preprocessing_version` | varchar | NULL 가능 | 전처리 버전 |
| `input_tokens` | int | NULL 가능 | 입력 토큰 수 |
| `stage_durations` | json | NULL 가능 | 단계별 처리시간 |
| `total_duration_ms` | bigint | NULL 가능 | AI 처리시간 |
| `started_at` | timestamp | NOT NULL | 시도 시작 시각 |
| `finished_at` | timestamp | NULL 가능 | 시도 종료 시각 |

유니크: (`job_id`, `attempt_no`)

### analysis_items

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 항목 ID |
| `job_id` | bigint | FK, NOT NULL | 분석 작업 |
| `field_type` | varchar | NOT NULL | `ELIGIBILITY_CONDITION`, `PERIOD`, `FINAL_DEADLINE`, `REQUIRED_DOCUMENT`, `APPLICATION_METHOD`, `REQUIRED_ACTION` (팀 확정) |
| `ai_item_id` | varchar | NOT NULL | AI가 준 항목 ID (`EL-001`, `DOC-001` 등). `required_actions`의 `dependency_item_ids`가 가리킴 (팀 확정, 노션에 없음) |
| `sort_order` | int | NOT NULL | 필드 안의 표시 순서 |
| `item_status` | varchar | NOT NULL | `PRESENT`, `NOT_FOUND`, `INSUFFICIENT_EVIDENCE`, `NOT_APPLICABLE` |
| `source_value` | text | NULL 가능 | 원문 값 |
| `title` | varchar(255) | NULL 가능 | AI가 생성한 항목 제목 |
| `normalized_value` | json | NULL 가능 | AI 구조화 값 |
| `evidence_quote` | text | NULL 가능 | 원문 근거 |
| `source_location` | json | NOT NULL | 원문 위치 |
| `review_required` | boolean | NOT NULL | 검토 필요 여부 |
| `review_reasons` | json | NOT NULL | 검토 사유 코드 목록 |
| `review_note` | text | NULL 가능 | 검토 사유 설명 |
| `edited_value` | json | NULL 가능 | 사용자 수정값 (`text`, `normalizedValue`) |
| `excluded` | boolean | NOT NULL | 제외 여부 |
| `confirmation_status` | varchar | NOT NULL | `DRAFT`, `CONFIRMED`, `NEEDS_RECONFIRM` |
| `confirmed_value` | json | NULL 가능 | 마지막 확정값, 재확정 전까지 체크리스트·일정의 기준 |
| `confirmed_at` | timestamp | NULL 가능 | 마지막 확정 시각 |
| `created_at` | timestamp | NOT NULL | 생성 시각 |
| `updated_at` | timestamp | NOT NULL | 수정 시각 |

인덱스: (`job_id`, `field_type`, `sort_order`)

### pending_changes

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 변경 ID |
| `job_id` | bigint | FK, NOT NULL | 분석 작업 |
| `source_item_id` | bigint | FK, NOT NULL | 변경을 일으킨 분석 항목 |
| `checklist_item_id` | bigint | FK, NULL 가능 | 변경 대상 체크리스트 항목 |
| `schedule_id` | bigint | FK, NULL 가능 | 변경 대상 일정 |
| `target_type` | varchar | NOT NULL | `CHECKLIST_ITEM`, `SCHEDULE` |
| `change_type` | varchar | NOT NULL | `CREATE`, `UPDATE`, `DELETE` |
| `before_value` | json | NULL 가능 | 변경 전 값 |
| `after_value` | json | NULL 가능 | 변경 후 값 |
| `status` | varchar | NOT NULL | `PENDING`, `APPLIED`, `DISCARDED` |
| `created_at` | timestamp | NOT NULL | 생성 시각 |
| `resolved_at` | timestamp | NULL 가능 | 처리 시각 |

`CREATE`는 아직 대상이 없으므로 대상 FK가 비어 있습니다. API의 `targetId`는 대상 FK 중 값이 있는 쪽으로 만듭니다.

### checklists

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 체크리스트 ID |
| `user_id` | bigint | FK, NOT NULL | 소유자, 목록 조회용 |
| `job_id` | bigint | FK, UNIQUE, NOT NULL | 분석 작업당 1개 |
| `title` | varchar | NOT NULL | 제목 |
| `created_at` | timestamp | NOT NULL | 생성 시각 |

인덱스: (`user_id`, `created_at`)

### checklist_items

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 체크리스트 항목 ID |
| `checklist_id` | bigint | FK, NOT NULL | 체크리스트 |
| `source_item_id` | bigint | FK, UNIQUE, NOT NULL | 원본 분석 항목 |
| `name` | varchar | NOT NULL | 항목 이름 |
| `completed` | boolean | NOT NULL | 완료 여부 |
| `sort_order` | int | NOT NULL | 표시 순서 |
| `created_at` | timestamp | NOT NULL | 생성 시각 |
| `updated_at` | timestamp | NOT NULL | 수정 시각 |
| `deleted_at` | timestamp | NULL 가능 | 사용자가 삭제한 시각 |

API의 `sourceType`은 원본 분석 항목의 `field_type`으로 만듭니다.

### schedules

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 일정 ID |
| `user_id` | bigint | FK, NOT NULL | 소유자, 목록 조회용 |
| `job_id` | bigint | FK, NOT NULL | 분석 작업 |
| `source_item_id` | bigint | FK, UNIQUE, NOT NULL | 원본 분석 항목 |
| `type` | varchar | NOT NULL | `PERIOD`, `DEADLINE` |
| `name` | varchar | NOT NULL | 일정 이름 |
| `start_at` | timestamp | NULL 가능 | 기간 시작 |
| `end_at` | timestamp | NULL 가능 | 기간 종료 |
| `deadline_at` | timestamp | NULL 가능 | 최종 마감 |
| `all_day` | boolean | NOT NULL | 시각 없이 날짜만 있는 일정 여부 |
| `created_at` | timestamp | NOT NULL | 생성 시각 |
| `updated_at` | timestamp | NOT NULL | 수정 시각 |
| `deleted_at` | timestamp | NULL 가능 | 사용자가 삭제한 시각 |

인덱스: (`user_id`, `deadline_at`), (`user_id`, `start_at`)

> **[팀 확정 2026-12-01]** 날짜 칼럼은 timestamp(`start_at`/`end_at`/`deadline_at`) + `all_day`로 합니다. AI가 `exact_datetime`처럼 시각까지 주기 때문입니다. **노션 ERD는 아직 date 타입(`start_date`/`end_date`/`deadline`)으로 남아 있으며, 이 문서가 확정본입니다.**

### analysis_stats

| 칼럼 | 타입 | 조건 | 설명 |
|---|---|---|---|
| `id` | bigint | PK | 통계 행 ID |
| `file_type` | varchar | NOT NULL | `PDF`, `IMAGE`, `HWP`, `DOCX` |
| `status` | varchar | NOT NULL | `SUCCEEDED`, `FAILED`, `TIMED_OUT` |
| `created_at` | timestamp | NOT NULL | 작업 생성 시각, 통계 기간 기준 |
| `completed_at` | timestamp | NOT NULL | 작업 종료 시각, 처리시간 계산에 사용 |

인덱스: (`created_at`, `file_type`)

- 분석 작업이 종료될 때 한 행을 저장하며, 다른 테이블과 연결하지 않습니다.
- 사용자 ID, 작업 ID, 파일명, 분석 내용은 저장하지 않아 작업·계정을 삭제해도 남습니다.
- 처리 중 건수는 `analysis_jobs`에서 세고, 요청 수는 종료 건수와 처리 중 건수를 더합니다.
- 계정 삭제로 취소된 분석은 종료 건수에 포함하지 않습니다.

---

## 3. API ↔ 저장 값 대응 (구현 시 주의)

| API 필드 | 테이블 칼럼 | 변환 |
|---|---|---|
| `jobId`, `itemId`, `checklistId`, `scheduleId`, `changeId`, `userId` | 각 테이블 `id` (bigint) | **숫자 그대로 반환 (팀 확정)** |
| `fileName` | `analysis_jobs.file_name` | 업로드 파트의 `filename` |
| `failure.code` / `failure.reuploadGuide` | `analysis_jobs.failure_code` / `reupload_guide` | `failure.message`는 저장하지 않고 코드별 문구로 만듦 |
| `fields.{결과필드}` | `analysis_items` (`field_type`으로 묶고 `sort_order`로 정렬) | 6개 필드가 항상 있어야 함 |
| `sourceType` (체크리스트) | 원본 `analysis_items.field_type` | `REQUIRED_DOCUMENT` 또는 `REQUIRED_ACTION` (팀 확정 코드값) |
| `before` / `after` | `pending_changes.before_value` / `after_value` | |
| `targetId` | `checklist_item_id` 또는 `schedule_id` 중 값이 있는 쪽 | `CREATE`는 둘 다 NULL |
| 일정 `startDate` / `endDate` / `deadline` | `schedules.start_at` / `end_at` / `deadline_at` (timestamp) + `all_day` | `all_day=true`면 `YYYY-MM-DD`, 아니면 `+09:00` 시각 문자열 (팀 확정) |
| 일정 생성 1회 제한 | `analysis_jobs.schedules_generated_at` | |
| 3분 마감 | `analysis_jobs.deadline_at` = `created_at` + 3분, 재시도에도 같음 | 인덱스 (`status`, `deadline_at`)로 마감 지난 `PROCESSING` 작업을 찾아 `TIMED_OUT` 처리 |
| 통계 | `analysis_stats` (종료 시 1행), 처리 중은 `analysis_jobs` | |

- `pending_changes.status` (`PENDING`, `APPLIED`, `DISCARDED`)는 API에 나오지 않음. 조회 API는 `PENDING`만 반환하는 것으로 보임.
- `checklist_items.sort_order`, `schedules.all_day`, `analysis_attempts`의 대부분 칼럼은 API 응답에 없음 (내부용).

---

## 4. 삭제 규칙

| API | 처리 |
|---|---|
| `DELETE /api/me` | 처리 중 분석을 취소하고 세션, 로그인 수단, 분석 데이터, 사용자 행을 삭제 |
| `DELETE /api/analysis-jobs/{jobId}` | 처리 중이면 `409 ANALYSIS_IN_PROGRESS`, 아니면 시도, 항목, 반영 대기 변경, 체크리스트, 일정을 삭제 |
| `DELETE /api/checklist-items/{itemId}` | 행을 지우지 않고 `deleted_at` 기록 |
| `DELETE /api/schedules/{scheduleId}` | 행을 지우지 않고 `deleted_at` 기록 |

- `analysis_stats`는 어느 삭제에서도 지우지 않습니다.
- 체크리스트 항목·일정이 삭제 표시되면 조회에서 제외하고, 재확정해도 다시 제안하지 않습니다.
- 임시 파일 경로는 저장하지 않습니다. 작업 ID로 임시 경로를 찾습니다.
- 세션은 Spring Session JDBC의 프레임워크 테이블을 쓰는 전제로 ERD에서 제외했습니다.

## 5. 후순위 테이블

| 우선순위 | 기능 | 테이블 |
|---|---|---|
| P1 | 외부 캘린더 | `external_calendar_connections`, `external_calendar_events` |
| P2 | 회원 관리, 이용 통계 | `user_status_histories`, `user_daily_activities` |
| P3 | 웹 푸시 | `push_subscriptions`, `notification_settings`, `notification_deliveries`, `schedules.version` 칼럼 |

Kakao 로그인(P3)은 `user_oauth_accounts`를 그대로 사용합니다. `users.role`, `users.status`는 관리자 API 전까지 `USER`, `ACTIVE`로 저장합니다.

## 6. API별 사용 테이블

| 묶음 | 메서드 | 경로 | 테이블 |
|---|---|---|---|
| 인증 | GET | `/api/auth/google` | 세션 |
| 인증 | GET | `/login/oauth2/code/google` | `users`, `user_oauth_accounts`, 세션 |
| 인증 | GET | `/api/auth/kakao` | 세션 |
| 인증 | GET | `/api/auth/kakao/callback` | `users`, `user_oauth_accounts`, 세션 |
| 인증 | POST | `/api/auth/logout` | 세션 |
| 인증 | GET | `/api/me` | `users`, 세션 |
| 인증 | DELETE | `/api/me` | 삭제 규칙 참고 |
| 문서 분석 | POST | `/api/analysis-jobs` | `analysis_jobs`, `analysis_attempts` |
| 문서 분석 | GET | `/api/analysis-jobs` | `analysis_jobs` |
| 문서 분석 | GET | `/api/analysis-jobs/{jobId}` | `analysis_jobs` |
| 문서 분석 | DELETE | `/api/analysis-jobs/{jobId}` | 삭제 규칙 참고 |
| 결과 검토·확정 | GET | `/api/analysis-jobs/{jobId}/result` | `analysis_jobs`, `analysis_items` |
| 결과 검토·확정 | PATCH | `/api/analysis-items/{itemId}` | `analysis_items` |
| 결과 검토·확정 | POST | `/api/analysis-jobs/{jobId}/confirm` | `analysis_items`, `pending_changes` |
| 결과 검토·확정 | GET | `/api/analysis-jobs/{jobId}/pending-changes` | `pending_changes` |
| 결과 검토·확정 | POST | `/api/analysis-jobs/{jobId}/pending-changes/resolve` | `pending_changes`, `checklist_items`, `schedules` |
| 체크리스트 | POST | `/api/checklists` | `analysis_items`, `checklists`, `checklist_items` |
| 체크리스트 | GET | `/api/checklists` | `checklists`, `checklist_items` |
| 체크리스트 | GET | `/api/checklists/{checklistId}` | `checklists`, `checklist_items`, `analysis_items` |
| 체크리스트 | PATCH | `/api/checklist-items/{itemId}` | `checklist_items` |
| 체크리스트 | DELETE | `/api/checklist-items/{itemId}` | `checklist_items` |
| 일정 | POST | `/api/schedules` | `analysis_jobs`, `analysis_items`, `schedules` |
| 일정 | GET | `/api/schedules` | `schedules` |
| 일정 | PATCH | `/api/schedules/{scheduleId}` | `schedules` |
| 일정 | DELETE | `/api/schedules/{scheduleId}` | `schedules` |

## 7. 협의 필요

| 항목 | 초안 | 논의할 점 |
|---|---|---|
| 확정값 보관 | `confirmed_value` 추가 | 재확정 전까지 이전 확정값을 쓰는 방식이 맞는지 |
| 체크리스트 기준 | 분석 작업당 1개 | 기능명세의 "같은 확정 결과" 기준을 작업 기준으로 바꿔도 되는지 |
| 삭제 방식 | 항목·일정은 삭제 표시, 작업·계정은 실제 삭제 | 항목 복구 기능 없이 삭제 표시만 둘지 |
| 제외 항목 재확정 | 확정 시 `confirmed_value`를 비움 | 현재 API는 제외 항목 확정을 `409`로 막으므로 규칙 변경 필요 |
| 법적 보존 | 칼럼 없음 | `409 RETENTION_REQUIRED`의 대상과 설정 방법을 정한 뒤 추가 |
| 통계 식별자 | `analysis_stats`에 작업 ID 없음 | 기능명세의 "분석 작업 식별자" 저장 문구를 고쳐도 되는지 |
| 결과 보관 기간 | 사용자가 삭제할 때까지 보관 | 자동 삭제 기간을 둘지 |
| ID 형식 | 내부 `bigint` | ✅ 숫자 그대로 노출 (팀 확정 2026-12-01) |
