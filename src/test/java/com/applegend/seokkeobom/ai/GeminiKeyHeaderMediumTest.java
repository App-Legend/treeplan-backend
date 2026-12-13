package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 서버에 GEMINI_API_KEY 가 없어도(예시 모드), 요청 헤더 X-Gemini-Key 로 받은 키로 Gemini 를 부른다.
 * 실제 Gemini 대신 같은 컴퓨터의 가짜 서버를 띄워, 그 서버가 받은 키를 확인한다.
 * 가짜 서버 주소를 설정에 넣느라 이 클래스만 스프링 컨텍스트가 따로 만들어지므로, 다른 테스트와 DB 가 섞이지 않게 H2 이름도 따로 쓴다.
 */
class GeminiKeyHeaderMediumTest extends ApiTestSupport {
    private static final String KEY_HEADER = "X-Gemini-Key";
    private static final String GOOD_KEY = "AIzaSyGoodKeyForTest_1234567890";
    private static final String BAD_KEY = "AIzaSyBadKeyForTest_0000000000";
    /** 가짜 Gemini 가 서버 오류(500)를 돌려주는 키 */
    private static final String DOWN_KEY = "AIzaSyDownKeyForTest_000000000";
    private static final String WORDS = "[\"새벽시장\",\"갯벌\",\"노을빛\",\"등대\",\"소금꽃\",\"파도소리\",\"모래성\",\"부두\",\"해무\",\"조개껍데기\"]";

    private static HttpServer fake;
    /** 가짜 Gemini 가 받은 요청의 x-goog-api-key */
    private static final List<String> seenKeys = new CopyOnWriteArrayList<>();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/models/", ex -> {
            String key = ex.getRequestHeaders().getFirst("x-goog-api-key");
            seenKeys.add(key);
            int status = 200;
            String body;
            if (DOWN_KEY.equals(key)) {
                status = 500;
                body = "{\"error\":{\"code\":500,\"status\":\"INTERNAL\"}}";
            } else if (BAD_KEY.equals(key)) {
                status = 400;
                body = "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\","
                        + "\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}";
            } else {
                String text = "{\"words\":" + WORDS + ",\"title\":\"키로 만든 아이디어\",\"summary\":\"사용자 키로 만든 요약입니다.\"}";
                body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":" + quote(text) + "}]}}]}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        fake.start();
        registry.add("app.ai.gemini-base-url", () -> "http://127.0.0.1:" + fake.getAddress().getPort());
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:keyheader;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @AfterAll
    static void stopFake() {
        fake.stop(0);
    }

    @BeforeEach
    void clear() {
        seenKeys.clear();
    }

    private JsonNode expandWithKey(String key) throws Exception {
        String token = signup();
        long sessionId = createSession(token).get("sessionId").asLong();
        long rootId = tree(token, categoryId(0), sessionId).get("groups").get(0).get("id").asLong();
        var req = post("/words/" + rootId + "/expand");
        if (key != null) req.header(KEY_HEADER, key);
        return json(perform(req, token, "{\"sessionId\":" + sessionId + "}", 200));
    }

    // ---------- 단어 확장 ----------

    @Test
    void expandUsesTheKeyFromTheHeader() throws Exception {
        JsonNode res = expandWithKey(GOOD_KEY);
        assertThat(res.get("aiMode").asText()).startsWith("gemini:");
        assertThat(res.get("words")).isNotEmpty();
        assertThat(seenKeys).containsOnly(GOOD_KEY);
    }

    @Test
    void expandWithoutHeaderStaysInMockMode() throws Exception {
        JsonNode res = expandWithKey(null);
        assertThat(res.get("aiMode").asText()).isEqualTo("mock");
        assertThat(seenKeys).isEmpty();
    }

    @Test
    void theKeyIsNeverEchoedBackInTheResponse() throws Exception {
        String token = signup();
        long sessionId = createSession(token).get("sessionId").asLong();
        long rootId = tree(token, categoryId(0), sessionId).get("groups").get(0).get("id").asLong();
        String body = perform(post("/words/" + rootId + "/expand").header(KEY_HEADER, GOOD_KEY), token,
                "{\"sessionId\":" + sessionId + "}", 200).getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain(GOOD_KEY);
    }

    @Test
    void geminiRejectingTheKeyGivesInvalidAiKey() throws Exception {
        String token = signup();
        long sessionId = createSession(token).get("sessionId").asLong();
        long rootId = tree(token, categoryId(0), sessionId).get("groups").get(0).get("id").asLong();
        var res = perform(post("/words/" + rootId + "/expand").header(KEY_HEADER, BAD_KEY), token,
                "{\"sessionId\":" + sessionId + "}", 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        assertThat(res.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(BAD_KEY);
    }

    @Test
    void malformedKeyGivesInvalidAiKeyWithoutCallingGemini() throws Exception {
        String token = signup();
        long sessionId = createSession(token).get("sessionId").asLong();
        long rootId = tree(token, categoryId(0), sessionId).get("groups").get(0).get("id").asLong();
        var res = perform(post("/words/" + rootId + "/expand").header(KEY_HEADER, "not a key"), token,
                "{\"sessionId\":" + sessionId + "}", 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        assertThat(seenKeys).isEmpty();
    }

    // ---------- 키 연결 확인 (POST /ai/key-check) ----------

    @Test
    void keyCheckWithGoodKeyCallsGeminiAndReportsRequestKey() throws Exception {
        var res = perform(post("/ai/key-check").header(KEY_HEADER, GOOD_KEY), signup(), null, 200);
        JsonNode body = json(res);
        assertThat(body.get("aiEnabled").asBoolean()).isTrue();
        assertThat(body.get("source").asText()).isEqualTo("REQUEST_KEY");
        assertThat(body.get("wordMode").asText()).startsWith("gemini:");
        assertThat(seenKeys).containsOnly(GOOD_KEY);
        assertThat(res.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(GOOD_KEY);
    }

    @Test
    void keyCheckWithRejectedKeyGivesInvalidAiKey() throws Exception {
        var res = perform(post("/ai/key-check").header(KEY_HEADER, BAD_KEY), signup(), null, 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        assertThat(res.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(BAD_KEY);
    }

    @Test
    void keyCheckWithMalformedKeyDoesNotCallGemini() throws Exception {
        var res = perform(post("/ai/key-check").header(KEY_HEADER, "not a key"), signup(), null, 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        assertThat(seenKeys).isEmpty();
    }

    @Test
    void keyCheckThatCannotReachGeminiIsNotReportedAsBadKey() throws Exception {
        var res = perform(post("/ai/key-check").header(KEY_HEADER, DOWN_KEY), signup(), null, 503);
        assertThat(code(res)).isEqualTo("AI_KEY_CHECK_FAILED");
    }

    @Test
    void keyCheckWithoutHeaderReportsMockMode() throws Exception {
        JsonNode body = json(perform(post("/ai/key-check"), guest(), null, 200));
        assertThat(body.get("aiEnabled").asBoolean()).isFalse();
        assertThat(body.get("source").asText()).isEqualTo("MOCK");
        assertThat(body.get("mode").asText()).isEqualTo("mock");
        assertThat(seenKeys).isEmpty();
    }

    @Test
    void keyCheckNeedsLogin() throws Exception {
        perform(post("/ai/key-check").header(KEY_HEADER, GOOD_KEY), null, null, 401);
        assertThat(seenKeys).isEmpty();
    }

    @Test
    void keyCheckIsLimitedPerUser() throws Exception {
        String token = guest();
        for (int i = 0; i < KeyCheckLimiter.MAX_PER_WINDOW; i++) {
            perform(post("/ai/key-check"), token, null, 200);
        }
        assertThat(code(perform(post("/ai/key-check"), token, null, 429))).isEqualTo("TOO_MANY_KEY_CHECKS");
        // 다른 사용자는 영향을 받지 않는다
        perform(post("/ai/key-check"), guest(), null, 200);
    }

    // ---------- 아이디어 생성 ----------

    @Test
    void ideaUsesTheKeyFromTheHeader() throws Exception {
        Drawn d = drawn();
        JsonNode idea = json(perform(post("/draws/" + d.drawId() + "/idea").header(KEY_HEADER, GOOD_KEY), d.token(), null, 200));
        assertThat(idea.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(idea.get("title").asText()).isEqualTo("키로 만든 아이디어");
        assertThat(idea.get("aiMode").asText()).startsWith("gemini:");
        assertThat(seenKeys).containsOnly(GOOD_KEY);
    }

    // ---------- 결과물 생성 ----------

    @Test
    void resultWithRejectedKeyGivesInvalidAiKeyAndCanBeRetriedWithoutKey() throws Exception {
        Drawn d = drawn();
        long ideaId = idea(d.token(), d.drawId()).get("ideaId").asLong();
        var res = perform(post("/ideas/" + ideaId + "/result").header(KEY_HEADER, BAD_KEY), d.token(), null, 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        // 실패한 결과물이 '만드는 중'으로 남아 막히지 않고, 키 없이(예시 모드) 바로 다시 만들 수 있다
        JsonNode retry = result(d.token(), ideaId);
        assertThat(retry.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(retry.get("aiMode").asText()).isEqualTo("mock");
    }

    @Test
    void ideaWithRejectedKeyGivesInvalidAiKeyAndCanBeRetriedWithoutKey() throws Exception {
        Drawn d = drawn();
        var res = perform(post("/draws/" + d.drawId() + "/idea").header(KEY_HEADER, BAD_KEY), d.token(), null, 400);
        assertThat(code(res)).isEqualTo("INVALID_AI_KEY");
        // 실패한 아이디어가 '만드는 중'으로 남아 막히지 않고, 키 없이(예시 모드) 바로 다시 만들 수 있다
        JsonNode retry = idea(d.token(), d.drawId());
        assertThat(retry.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(retry.get("aiMode").asText()).isEqualTo("mock");
    }
}
