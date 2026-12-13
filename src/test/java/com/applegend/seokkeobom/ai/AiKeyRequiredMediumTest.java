package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 배포 기본 설정(app.ai.mock-words=false): 쓸 Gemini 키가 없으면 가짜 단어를 만들지 않고 키를 연결하라고 안내한다.
 * 아이디어·실행안은 지금처럼 예시 모드로 만든다.
 * 설정이 달라 스프링 컨텍스트가 따로 만들어지므로 H2 이름도 따로 쓴다.
 */
class AiKeyRequiredMediumTest extends ApiTestSupport {
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.ai.mock-words", () -> "false");
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:keyrequired;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
    }

    @Test
    void expandWithoutAnyKeyAsksToConnectAKeyAndMakesNoFakeWords() throws Exception {
        String token = signup();
        long sessionId = createSession(token).get("sessionId").asLong();
        long cat = categoryId(0);
        long rootId = tree(token, cat, sessionId).get("groups").get(0).get("id").asLong();

        var res = perform(post("/words/" + rootId + "/expand"), token, "{\"sessionId\":" + sessionId + "}", 400);
        assertThat(code(res)).isEqualTo("AI_KEY_REQUIRED");
        assertThat(json(res).get("message").asText()).contains("Gemini API 키를 연결");

        JsonNode tree = tree(token, cat, sessionId);
        assertThat(tree.get("wordCount").asInt()).as("가짜 단어가 저장되지 않는다").isZero();
    }

    @Test
    void guestsAreAskedTheSameWay() throws Exception {
        String token = guest();
        long sessionId = createSession(token).get("sessionId").asLong();
        long rootId = tree(token, categoryId(1), sessionId).get("groups").get(0).get("id").asLong();
        var res = perform(post("/words/" + rootId + "/expand"), token, "{\"sessionId\":" + sessionId + "}", 400);
        assertThat(code(res)).isEqualTo("AI_KEY_REQUIRED");
    }

    @Test
    void keyCheckStillReportsMockModeWithoutKey() throws Exception {
        JsonNode body = json(perform(post("/ai/key-check"), signup(), null, 200));
        assertThat(body.get("aiEnabled").asBoolean()).isFalse();
        assertThat(body.get("source").asText()).isEqualTo("MOCK");
    }
}
