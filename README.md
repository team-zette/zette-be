# Zette Backend

제때(Zette)는 공공문서에서 신청 조건, 접수 기간, 최종 마감일, 제출 서류, 신청 방법, 해야 할 일을 추출해 체크리스트와 일정으로 관리하는 서비스입니다. 사용자는 추출값을 원문 근거와 비교한 뒤 수정·제외·확정할 수 있습니다.

## 기술 스택

| 구분 | 기술과 구현 상태 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.2, Gradle Wrapper |
| 로컬 DB | Docker Compose, MySQL 8.4, Spring Data JPA, Flyway |
| AI | **Python 3.12** 기반입니다. PyMuPDF로 PDF 텍스트를 읽고 Tesseract로 스캔 PDF·PNG/JPG/JPEG를 OCR합니다. DOCX는 python-docx, HWP 5.x는 olefile을 사용합니다. |
| AI 연동 | 내부 동기 HTTP 계약은 합의됐습니다. 파서와 OCR 코드가 있으며, HTTP 서버 및 Gemini 추출 연동은 구현 전입니다. |

확인 기준은 [백엔드 빌드 설정](build.gradle), [AI 저장소 README](https://github.com/team-zette/zette-ai/blob/423ee4d683c841863862df4441dc64e6aa87f077/README.md), [AI 연동 계약](https://github.com/team-zette/zette-ai/blob/423ee4d683c841863862df4441dc64e6aa87f077/docs/ai_backend_integration_contract.md)입니다.

## 주요 기능

2026년 11월 3일자 프론트↔백엔드 API 명세 P0 v2의 협의 범위입니다.

- **인증 기반** — Google OAuth 로그인과 JDBC 세션 인증 환경
- **문서 분석** — 파일 한 개 업로드, 작업 상태와 추출 결과 조회
- **결과 검토** — 추출값과 원문 위치 확인, 항목 수정·제외·확정
- **체크리스트·일정** — 확정한 제출 서류와 할 일로 체크리스트를 만들고 기간·마감일을 일정으로 관리

백엔드는 분석 작업을 접수한 뒤 내부 `POST /api/v1/analyze`를 별도 작업에서 호출합니다. AI는 같은 서버에서 별도 프로세스로 실행하고 외부 접근을 차단합니다. 백엔드는 결과 저장과 작업 상태 갱신을 담당하며, 분석 종료 후 업로드 원본을 정리합니다. [AI 연동 계약](https://github.com/team-zette/zette-ai/blob/423ee4d683c841863862df4441dc64e6aa87f077/docs/ai_backend_integration_contract.md)

## 로컬 DB 실행

JDK 21과 Docker Compose가 필요합니다. Docker Desktop을 켜고 저장소 루트에서 명령을 실행합니다.

### 1. 환경 설정과 MySQL 실행

```bash
docker compose version
cp -n .env.example .env
docker compose up -d db
docker compose logs -f db
```

`.env`에는 로컬 DB 이름, 사용자명과 비밀번호를 설정합니다. `.env.example`은 팀과 공유하는 예시 파일입니다. MySQL은 빈 볼륨에서 처음 실행될 때 `.env`를 읽어 DB와 계정을 생성합니다. 기본 DB는 `zette`, 맥에서 접속할 주소는 `127.0.0.1:3307`입니다. 초기화 후 `.env`의 비밀번호를 변경한다면 MySQL 계정의 비밀번호도 함께 변경해야 합니다.

로그에 `port: 3306`과 함께 `ready for connections`가 나오면 `Ctrl+C`로 로그 보기를 종료합니다. MySQL은 백그라운드에서 계속 실행됩니다.

### 2. 애플리케이션 실행과 확인

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew test
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

다른 터미널에서 헬스 체크를 요청합니다.

```bash
curl -fsS http://localhost:8080/actuator/health
```

응답에 `"status":"UP"`이 있고, 애플리케이션 로그에서 Flyway가 MySQL에 연결됐는지 확인합니다. 첫 SQL이 추가되기 전에는 `No migrations found`가 표시될 수 있습니다. 서비스 테이블을 추가할 때는 `src/main/resources/db/migration/`에 Flyway SQL 파일을 둡니다.

### 3. 로컬 Swagger UI

애플리케이션을 `local` 프로필로 실행한 뒤 [Swagger UI](http://localhost:8080/swagger-ui.html)에서 백엔드가 노출하는 프론트 API의 요청·응답을 확인하고 호출할 수 있습니다. OpenAPI JSON은 `http://localhost:8080/v3/api-docs`에서 제공합니다.

Swagger UI와 OpenAPI 문서는 `local` 프로필에서만 활성화됩니다. 내부 AI 분석 API는 Swagger 문서에 포함하지 않습니다.

### 4. Google OAuth 로컬 테스트

`.env`에 Google Cloud Console에서 발급한 값을 입력합니다. 실제 비밀값은 커밋하지 않습니다.

```dotenv
GOOGLE_CLIENT_ID=발급받은-client-id
GOOGLE_CLIENT_SECRET=발급받은-client-secret
FRONTEND_URL=http://localhost:5173
SESSION_COOKIE_SECURE=false
```

Google Cloud Console의 승인된 redirect URI에는 다음 주소를 등록해야 합니다.

```text
http://localhost:8080/login/oauth2/code/google
```

로컬 서버를 실행한 뒤 브라우저 주소창에서 로그인 시작 경로로 이동합니다.

```text
http://localhost:8080/api/auth/google
```

로그인 성공 시 Spring Session JDBC에 세션이 저장되고, 로그인 시각부터 8시간이 지나면 요청이 있더라도 세션이 만료됩니다. 로그인 후 같은 브라우저에서 Swagger UI를 열면 세션 쿠키가 전송되므로 보호 API의 GET 요청을 확인할 수 있습니다.

`GET /api/me`는 사용자 정보와 로그인 완료부터 8시간 후의 세션 만료 시각을 반환합니다. `POST /api/auth/logout`은 현재 세션만 폐기하고 세션·CSRF 쿠키를 만료한 뒤 빈 본문으로 `204`를 반환합니다. 로그아웃 이후 기존 쿠키로 보호 API에 접근하면 `401`입니다.

상태를 변경하는 POST·PATCH·DELETE 요청은 CSRF 보호 대상입니다. 브라우저 클라이언트는 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 요청 헤더로 전달해야 합니다. 로컬 HTTP에서는 `SESSION_COOKIE_SECURE=false`를 사용하고, HTTPS 배포 환경에서는 `true`로 설정합니다.

인증 환경과 전체 회귀 테스트는 다음 명령으로 확인합니다.

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew test
```

로그아웃·내 정보·계정 삭제 API는 후속 인증 API 작업 범위입니다.

작업을 마치면 `docker compose stop db`로 MySQL을 멈출 수 있습니다. 로컬 DB 데이터는 볼륨에 보관됩니다.

## Git Convention

### 1. 브랜치 전략과 이름

`dev`에서 작업 브랜치를 분기하고, 리뷰 후 `dev`에 병합합니다. 작업 브랜치는 `<type>/<작업명>` 형식을 사용하고 작업명은 소문자와 하이픈으로 작성합니다.

| 유형 | 사용 기준 | 예시 |
| --- | --- | --- |
| `feature` | 기능 추가 | `feature/analysis-upload` |
| `fix` | 오류 수정 | `fix/analysis-timeout` |
| `refactor` | 동작을 유지하는 구조 개선 | `refactor/separate-ai-client` |
| `test` | 테스트 추가·수정 | `test/analysis-ownership` |
| `docs` | 문서 추가·수정 | `docs/swagger-convention` |
| `chore` | 빌드·설정·의존성 | `chore/bootstrap-spring-boot` |

### 2. 작업 흐름과 브랜치 보호

```bash
git switch main
git pull --ff-only origin main
git switch -c feature/analysis-upload
# 변경 및 확인 후
git push -u origin feature/analysis-upload
```

GitHub에서 `main`을 대상으로 PR을 엽니다. `main`에는 직접 푸시하지 않으며 긴급 수정도 작업 브랜치에서 리뷰를 거칩니다. 필수 검사와 브랜치 보호는 적용된 GitHub 설정을 따릅니다.

### 3. 커밋·이슈·PR 제목

커밋은 `<type>: <변경 요약>`으로 작성합니다. 이슈와 PR은 같은 유형을 대문자로 표시한 `[TYPE] <변경 요약>` 형식을 사용합니다.

```text
feature: 문서 분석 작업 접수 추가
fix: 만료된 분석 응답 반영 차단
[FEATURE] 분석 상태 조회 추가
[DOCS] 업로드 오류 응답 예시 추가
```

PR 본문에는 변경 이유, 확인 방법과 결과, 프론트 API·AI 계약·DB에 미치는 영향을 적습니다. 관련 이슈가 있으면 링크합니다.

### 4. 리뷰와 병합

- 리뷰어가 변경 범위와 검증 결과를 확인하고, 수정 요청이 반영된 뒤 병합합니다.
- API 변경은 프론트 명세와 Swagger 문서를 함께 확인합니다. AI 계약 변경은 AI 담당자와 스키마·예시·검증기의 변경 범위를 맞춥니다.
- 저장 구조 변경은 기존 데이터 영향과 마이그레이션 방법을 확인합니다.
- 테스트하지 못한 항목은 사유를 남기고, 적용된 필수 검사의 결과를 확인합니다.
- 코드·로그·테스트·PR 본문에 업로드 원문, 개인정보, 비밀값이 포함됐는지 확인합니다.

## 문서

- [Swagger Convention](docs/swagger-convention.md)
- [Backend Coding Convention](docs/backend-coding-convention.md)
