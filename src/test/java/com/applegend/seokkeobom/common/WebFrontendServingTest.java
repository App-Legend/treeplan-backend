package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.testsize.LargeTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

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
            Files.writeString(dir.resolve("assets/redeploy.html"), "<p>first-build</p>");
            epoch(dir.resolve("assets/redeploy.html"));
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 이미지 도구(Jib)처럼 파일 수정 시각을 1970-01-01 00:00:01 로 맞춘다 */
    private static void epoch(Path file) throws IOException {
        Files.setLastModifiedTime(file, FileTime.fromMillis(1000));
    }

    private ResponseEntity<String> get(String path, String header, String value) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(header, value);
        return http.exchange("http://localhost:" + port + path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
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

    /**
     * 12/13 흰 화면 버그: 수정 시각이 늘 1970 이라 브라우저가 "1970 이후 바뀌었어?" 라고 물으면 304 를 받아 옛 화면을 썼다.
     * 수정 시각은 쓰지 않고, 내용이 바뀌면 ETag 가 달라져 새 내용을 받아야 한다.
     */
    @Test
    void redeployedFilesAreNotServedFromStaleCacheEvenWithEpochTimestamps() throws IOException {
        Path file = WEB_DIR.resolve("assets/redeploy.html");
        ResponseEntity<String> first = get("/assets/redeploy.html");
        assertThat(first.getHeaders().getLastModified()).as("수정 시각을 보내지 않는다").isEqualTo(-1);
        String etag = first.getHeaders().getETag();
        assertThat(etag).as("내용으로 만든 ETag").isNotBlank();
        assertThat(first.getHeaders().getCacheControl()).isEqualTo("no-cache");

        ResponseEntity<String> oldBrowser = get("/assets/redeploy.html", "If-Modified-Since", "Thu, 01 Jan 1970 00:00:01 GMT");
        assertThat(oldBrowser.getStatusCode().value()).as("수정 시각으로 304 를 주지 않는다").isEqualTo(200);
        assertThat(get("/assets/redeploy.html", "If-None-Match", etag).getStatusCode().value())
            .as("내용이 같으면 304").isEqualTo(304);

        // 다시 배포: 내용은 바뀌고 수정 시각은 그대로 1970
        Files.writeString(file, "<p>second-build</p>");
        epoch(file);
        ResponseEntity<String> after = get("/assets/redeploy.html", "If-None-Match", etag);
        assertThat(after.getStatusCode().value()).as("내용이 바뀌면 새로 받는다").isEqualTo(200);
        assertThat(after.getBody()).contains("second-build");
        assertThat(after.getHeaders().getETag()).isNotEqualTo(etag);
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
