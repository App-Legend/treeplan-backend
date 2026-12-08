package com.applegend.seokkeobom.db;

import com.applegend.seokkeobom.testsize.LargeTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Large: EKS 운영(deploy/classroom-eks/apps/team2)과 같은 PostgreSQL 16 을 Docker 로 띄우고,
 * 같은 방식(prod 프로필, DB_URL·DB_USERNAME·DB_PASSWORD)으로 실제 포트의 앱이 연결·저장하는지 확인한다.
 * Docker 가 없는 PC 에서는 건너뛴다 (GitHub Actions 러너에는 Docker 가 있다).
 */
@LargeTest
@DisplayName("[Large] 운영 PostgreSQL 연결")
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("prod")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PostgresConnectionLargeTest {
    private static final String DATABASE = "seokkeobom";
    private static final String USER = "team2";
    private static final String PASSWORD = "team2-password";

    /** postgres 이미지는 초기화용 임시 서버를 한 번 띄웠다 내리므로 준비 완료 로그가 두 번 나온다 */
    @Container
    static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:16")
            .withEnv("POSTGRES_DB", DATABASE)
            .withEnv("POSTGRES_USER", USER)
            .withEnv("POSTGRES_PASSWORD", PASSWORD)
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*", 2)
                    .withStartupTimeout(Duration.ofMinutes(3)));

    /** treeplan.yaml 과 같은 환경변수 이름으로 넣는다 */
    @DynamicPropertySource
    static void productionLikeEnv(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", () -> "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
                + "/" + DATABASE);
        registry.add("DB_USERNAME", () -> USER);
        registry.add("DB_PASSWORD", () -> PASSWORD);
        registry.add("spring.datasource.hikari.connection-timeout", () -> "5000");
    }

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcTemplate jdbc;

    /** 배포 서버·클러스터가 부르는 그대로의 주소 (TestRestTemplate 이 /api 를 덧붙이지 않게 전체 주소로 쓴다) */
    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Test
    @DisplayName("앱이 붙은 DB 가 정말 PostgreSQL 16 이다")
    void connectedDatabaseIsPostgres16() {
        String version = jdbc.queryForObject("show server_version", String.class);

        assertThat(version).startsWith("16.");
    }

    @Test
    @DisplayName("클러스터 probe 처럼 GET /common/health 와 /api/common/health 가 200, database=up")
    void healthCheckOnRealPortReportsUp() {
        for (String path : new String[] {"/common/health", "/api/common/health"}) {
            ResponseEntity<JsonNode> res = http.getForEntity(url(path), JsonNode.class);

            assertThat(res.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
            assertThat(res.getBody().path("database").asText()).as(path).isEqualTo("up");
        }
    }

    @Test
    @DisplayName("POST /api/auth/guest 로 만든 사용자가 PostgreSQL users 테이블에 저장된다")
    void guestSignupIsStoredInPostgres() {
        Integer before = jdbc.queryForObject("select count(*) from users", Integer.class);

        ResponseEntity<JsonNode> res = http.postForEntity(url("/api/auth/guest"), null, JsonNode.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(res.getBody().path("accessToken").asText()).isNotBlank();
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("시작할 때 카테고리 3개가 PostgreSQL 에 채워져 API 로 보인다")
    void seededCategoriesAreServedFromPostgres() {
        ResponseEntity<JsonNode> res = http.getForEntity(url("/api/categories"), JsonNode.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).hasSize(3);
        assertThat(jdbc.queryForObject("select count(*) from categories", Integer.class)).isEqualTo(3);
    }
}
