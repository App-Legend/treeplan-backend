package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.testsize.LargeTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 합친 배포(#32): 화면 폴더가 있으면 컨테이너 루트(/)에서 화면을 주고, /api 와 헬스체크는 그대로인지 실제 Tomcat에서 본다 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@LargeTest
class WebFrontendServingTest {
    static final Path WEB_DIR = createWebDir();

    @Autowired TestRestTemplate http;
    @LocalServerPort int port;

    @DynamicPropertySource
    static void webDir(DynamicPropertyRegistry registry) {
        registry.add("app.web.dir", WEB_DIR::toString);
    }

    private static Path createWebDir() {
        try {
            Path dir = Files.createTempDirectory("treeplan-web");
            Files.createDirectories(dir.resolve("assets"));
            Files.writeString(dir.resolve("index.html"), "<!doctype html><title>TreePlan-web-marker</title>");
            Files.writeString(dir.resolve("assets/app.js"), "console.log('app-js-marker')");
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** TestRestTemplate은 상대 주소에 /api 를 붙이므로, 서버 루트 기준 전체 주소로 부른다 */
    private ResponseEntity<String> get(String path) {
        return http.getForEntity("http://localhost:" + port + path, String.class);
    }

    @Test
    void rootServesIndexHtml() {
        for (String path : new String[] {"/", "/index.html", "/?from=test"}) {
            ResponseEntity<String> res = get(path);
            assertThat(res.getStatusCode().value()).as(path).isEqualTo(200);
            assertThat(res.getBody()).as(path).contains("TreePlan-web-marker");
            assertThat(res.getHeaders().getContentType().toString()).as(path).startsWith("text/html");
        }
    }

    @Test
    void assetsAreServedWithoutLogin() {
        ResponseEntity<String> res = get("/assets/app.js");
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).contains("app-js-marker");
        assertThat(get("/assets/missing.js").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void apiAndHealthStayAsBefore() {
        for (String path : new String[] {"/common/health", "/api/common/health"}) {
            ResponseEntity<String> res = get(path);
            assertThat(res.getStatusCode().value()).as(path).isEqualTo(200);
            assertThat(res.getBody()).as(path).contains("\"database\":\"up\"");
        }
        assertThat(get("/common/deploy-demo").getBody()).contains("team-v1");
        assertThat(get("/api/sessions").getStatusCode().value()).isEqualTo(401);
        assertThat(get("/api/categories").getStatusCode().value()).isEqualTo(200);
    }
}
