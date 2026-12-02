# seokkeobom-api

[![Deploy (main)](https://github.com/App-Legend/treeplan-backend/actions/workflows/deploy.yml/badge.svg?branch=main)](https://github.com/App-Legend/treeplan-backend/actions/workflows/deploy.yml)
[![Dev Registry (dev)](https://github.com/App-Legend/treeplan-backend/actions/workflows/dev-registry.yml/badge.svg?branch=dev)](https://github.com/App-Legend/treeplan-backend/actions/workflows/dev-registry.yml)

Treeplan 백엔드 (Spring Boot 3.5, Java 21). 프론트엔드는 별도 레포로 분리되어 있다.

## 로컬 실행

1. PostgreSQL 준비 (기본값: `localhost:5433/seokkeobom`, 계정 `seokkeobom` / `seokkeobom`)
2. 레포 최상위에 `.env` 를 두면 자동으로 읽는다 (git 제외). 환경변수가 있으면 그쪽이 우선.

   ```properties
   DB_URL=jdbc:postgresql://localhost:5433/seokkeobom
   DB_USERNAME=seokkeobom
   DB_PASSWORD=seokkeobom
   JWT_SECRET=32바이트-이상의-비밀값
   GEMINI_API_KEY=        # 비우면 예시(mock) 모드
   CORS_ORIGINS=http://localhost:5173
   ```

3. 실행

   ```bash
   ./gradlew bootRun
   ```

   API 는 `http://localhost:8080/api` 아래에 열린다. 상태 확인: `GET /api/actuator/health`

## 테스트

테스트는 **무엇을 띄우는지**에 따라 Small · Medium · Large 로 나눈다. 기준표는 [docs/TESTING.md](docs/TESTING.md).
모든 테스트 클래스는 `@SmallTest` / `@MediumTest` / `@LargeTest` 중 하나를 달아야 하고, `TestSizeRulesTest` 가 이를 검사한다.

| 크기 | 무엇을 띄우나 | 실행 | 개수 |
| --- | --- | --- | ---: |
| Small | 스프링·DB 없이 클래스 하나 (가짜 객체만) | `./gradlew testSmall` | 34 |
| Medium | 스프링 + 테스트 DB, 한 프로세스 (MockMvc, 127.0.0.1 가짜 서버) | `./gradlew testMedium` | 81 |
| Large | 실제 포트 + Docker DB (운영과 같은 PostgreSQL 16, DB_HOST 용 MySQL 8) | `./gradlew testLarge` | 10 |

```bash
./gradlew test          # 전체 (Docker 가 없으면 Docker 를 쓰는 Large 는 건너뜀)
./gradlew testSmall testMedium testLarge --continue   # 크기별로 돌리고 크기별 리포트를 만든다 (CI 와 같음)
```

PR 과 push 마다 GitHub Actions 가 크기별로 테스트를 돌리고:
- 실행 화면 **Summary** 에 크기별 표(테스트 수, 실패, 건너뜀, 성공률)를 찍는다.
- **Artifacts**(`test-reports`, `dev-test-reports`)에 HTML 리포트를 남긴다. `reports/tests/index.html` 을 열면 크기별 표가 있고, 크기 이름을 누르면 아래 리포트로 넘어간다:
  - `reports/tests/testSmall/index.html`, `testMedium/index.html`, `testLarge/index.html`: 크기별
  - `reports/tests/all/index.html`: 세 크기를 합친 전체
TDD 는 실패하는 테스트를 먼저 커밋(RED)하고 구현을 커밋(GREEN)한다 — 예: DB 연결(PR #6), 테스트 크기 규칙(`TestSizeRulesTest`).

### 최근 테스트 결과

**125개 테스트, 실패 0, 건너뜀 0 — 성공률 100%**

| 크기 | 테스트 클래스 | 개수 |
| --- | --- | ---: |
| Small | `TestSizeRulesTest`, `DatabaseConnectionConfigSmallTest`, `PromptBuilderSmallTest`, `SubcategoriesSmallTest`, `StringListConverterSmallTest`, `GlobalExceptionHandlerSmallTest`, `HealthControllerSmallTest`, `JwtProviderTest` | 34 |
| Medium | `CoreFlowTest`, `AuthControllerTest`, `CategoryControllerTest`, `SessionControllerTest`, `DrawControllerTest`, `IdeaControllerTest`, `ResultControllerTest`, `HistoryControllerTest`, `HealthControllerTest`, `ErrorResponseMediumTest`, `GeminiAiClientTest`, `DbHostDataSourceMediumTest` | 81 |
| Large | `PostgresConnectionLargeTest`, `MySqlConnectionLargeTest`, `RootHealthPathTest` | 10 |

![Gradle 테스트 리포트 (크기 구분 전, 95개 기준)](docs/images/test-summary.png)

## 배포

`main` 에 push 하면 GitHub Actions (`.github/workflows/deploy.yml`) 가 테스트 후 이미지를 ECR 에 올린다.
