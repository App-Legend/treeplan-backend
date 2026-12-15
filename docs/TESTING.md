# 테스트 크기 기준 (Small · Medium · Large)

테스트는 **무엇을 띄우는지**로 크기를 나눈다. 모든 테스트 클래스는 `@SmallTest`, `@MediumTest`, `@LargeTest` 중 정확히 하나를 단다.
`TestSizeRulesTest`(Small)가 이 규칙을 지키는지 매번 검사하므로, 크기가 없거나 기준을 어기면 빌드가 실패한다.

| | Small | Medium | Large |
|---|---|---|---|
| 무엇을 확인 | 클래스 하나의 규칙·계산 | 스프링이 엮은 기능 (API, 보안, DB 저장) | 배포 환경과 같은 실제 동작 |
| 스프링 | ✕ | ○ (`@SpringBootTest`, MockMvc) | ○ (`RANDOM_PORT` 실제 서버) |
| DB | ✕ (가짜 객체만) | 테스트 DB (로컬 H2, CI PostgreSQL 서비스) | Docker 로 띄운 실제 DB |
| 네트워크 | ✕ | 같은 컴퓨터(127.0.0.1)의 가짜 서버까지 | 실제 포트, Docker |
| 속도 | 아주 빠름 (ms) | 수 초 | 수십 초 |
| 실행 | `./gradlew testSmall` | `./gradlew testMedium` | `./gradlew testLarge` |

`./gradlew test` 는 셋 모두 실행한다. Large 중 Docker 를 쓰는 테스트는 Docker 가 없는 PC 에서 건너뛴다 (CI 러너에는 Docker 가 있다).

크기별 리포트는 `build/reports/tests/testSmall|testMedium|testLarge/index.html`, 셋을 합친 리포트는 `build/reports/tests/all/index.html` 이다.
커버리지(테스트가 코드의 몇 % 를 실제로 실행했는지)는 테스트를 돌린 뒤 `./gradlew jacocoTestReport` 로 만든다. 돌린 테스트 작업의 결과를 모두 합치며, 리포트는 `build/reports/jacoco/test/html/index.html` 이다. CI 는 전체 라인·분기 비율을 실행 화면 Summary 에 남기고, HTML 리포트를 Artifacts 에 함께 올린다.
CI 는 `test` 대신 크기별 작업 셋을 돌린다. 그래서 크기 표시가 없는 테스트는 CI 에서 실행되지 않는데, 그런 테스트가 생기면 `TestSizeRulesTest`(Small)가 실패해서 바로 드러난다.

## 어디에 넣을지 고르는 법

1. 스프링 없이 `new` 로 만들어 확인할 수 있으면 **Small**.
2. 스프링 빈·보안 필터·JPA 저장이 함께 움직여야 하면 **Medium** (`ApiTestSupport` 를 상속하면 자동으로 Medium).
3. 실제 포트로 요청하거나, 운영과 같은 DB 를 Docker 로 띄워야 하면 **Large**.

## TDD 순서

새 기능·버그는 실패하는 테스트를 먼저 커밋하고(RED), 그다음 구현을 커밋한다(GREEN).
이미 있는 동작을 지키려고 추가하는 테스트(특성 테스트)는 처음부터 통과할 수 있으며, PR 에 그렇게 적는다.
