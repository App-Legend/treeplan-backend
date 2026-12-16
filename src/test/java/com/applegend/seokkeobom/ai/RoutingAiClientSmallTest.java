package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 요청 헤더로 받은 Gemini 키가 있으면 그 키로, 없으면 서버 기본 클라이언트로 AI 를 부른다. */
@SmallTest
class RoutingAiClientSmallTest {
    private static final GenerationContext IDEA = new GenerationContext("food", "음식", List.of("김치", "우주", "택배"),
            null, null, List.of(), "", null);
    private static final WordContext WORDS = new WordContext("food", "음식", "재료", List.of(), List.of(), 3, List.of());
    private static final String USER_KEY = "AIzaSyUserKeyForTest_1234567890";

    /** 이름으로 어느 클라이언트가 불렸는지 알아볼 수 있는 가짜 */
    private record Named(String name) implements AiClient {
        public IdeaDraft generateIdea(GenerationContext ctx) { return new IdeaDraft(name, name); }
        public Map<String, String> generateResult(GenerationContext ctx) { return Map.of("who", name); }
        public List<String> generateWords(WordContext ctx) { return List.of(name); }
        public String mode() { return name; }
    }

    private final AtomicReference<String> header = new AtomicReference<>();
    private final List<String> factoryKeys = new ArrayList<>();

    private RoutingAiClient routing() {
        return new RoutingAiClient(new Named("server"), key -> {
            factoryKeys.add(key);
            return new Named("user:" + key);
        }, header::get);
    }

    @Test
    void usesServerClientWhenThereIsNoKeyHeader() {
        header.set(null);
        RoutingAiClient ai = routing();
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("server");
        assertThat(ai.generateWords(WORDS)).containsExactly("server");
        assertThat(ai.mode()).isEqualTo("server");
        assertThat(factoryKeys).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void blankKeyHeaderMeansNoKey(String blank) {
        header.set(blank);
        assertThat(routing().generateIdea(IDEA).title()).isEqualTo("server");
        assertThat(factoryKeys).isEmpty();
    }

    @Test
    void usesClientBuiltFromTheKeyHeader() {
        header.set(USER_KEY);
        RoutingAiClient ai = routing();
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("user:" + USER_KEY);
        assertThat(ai.generateResult(null)).containsEntry("who", "user:" + USER_KEY);
        assertThat(ai.generateWords(WORDS)).containsExactly("user:" + USER_KEY);
        assertThat(ai.mode()).isEqualTo("user:" + USER_KEY);
        assertThat(ai.wordMode()).isEqualTo("user:" + USER_KEY);
    }

    @Test
    void trimsSurroundingWhitespaceOfTheKey() {
        header.set("  " + USER_KEY + "\n");
        routing().generateIdea(IDEA);
        assertThat(factoryKeys).containsOnly(USER_KEY);
    }

    @Test
    void followsTheKeyOfEachRequestAndDoesNotRemember() {
        RoutingAiClient ai = routing();
        header.set("AIzaFirstKey_1234567890");
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("user:AIzaFirstKey_1234567890");
        header.set("AIzaSecondKey_1234567890");
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("user:AIzaSecondKey_1234567890");
        header.set(null);
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("server");
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "has space inside 1234567890", "한글키입니다한글키입니다한글키", "key\nwith-newline-1234567890",
            "key,with,commas-1234567890", "key\"quote-1234567890"})
    void rejectsMalformedKeysWithoutRevealingThem(String bad) {
        header.set(bad);
        assertThatThrownBy(() -> routing().generateIdea(IDEA))
                .isInstanceOf(AiKeyException.class)
                .hasMessageContaining("Gemini 키")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(bad.strip()));
        assertThat(factoryKeys).isEmpty();
    }

    @Test
    void aProblemWithTheServerKeyIsNotBlamedOnTheUser() {
        AiClient brokenServerKey = new AiClient() {
            public IdeaDraft generateIdea(GenerationContext ctx) { throw new AiKeyException("서버 키 거절"); }
            public Map<String, String> generateResult(GenerationContext ctx) { throw new AiKeyException("서버 키 거절"); }
            public List<String> generateWords(WordContext ctx) { throw new AiKeyException("서버 키 거절"); }
            public String mode() { return "server"; }
        };
        header.set(null);
        RoutingAiClient ai = new RoutingAiClient(brokenServerKey, key -> new Named("user"), header::get);
        assertThatThrownBy(() -> ai.generateIdea(IDEA))
                .isInstanceOf(AiException.class)
                .isNotInstanceOf(AiKeyException.class);
    }

    @Test
    void rejectsTooLongKeys() {
        header.set("A".repeat(300));
        assertThatThrownBy(() -> routing().generateWords(WORDS)).isInstanceOf(AiKeyException.class);
        assertThat(factoryKeys).isEmpty();
    }
    // ---------- 키가 없을 때 단어 (app.ai.mock-words=false) ----------

    /** 서버 키가 없는(예시 모드) 서버 기본 클라이언트 */
    private record Mock() implements AiClient {
        public IdeaDraft generateIdea(GenerationContext ctx) { return new IdeaDraft("mock", "mock"); }
        public Map<String, String> generateResult(GenerationContext ctx) { return Map.of("who", "mock"); }
        public List<String> generateWords(WordContext ctx) { return List.of("가짜"); }
        public String mode() { return MockAiClient.MODE; }
    }

    @Test
    void withoutAnyKeyWordsAskForAKeyButIdeasStayInMockMode() {
        header.set(null);
        RoutingAiClient ai = new RoutingAiClient(new Mock(), key -> new Named("user:" + key), header::get, false);
        assertThatThrownBy(() -> ai.generateWords(WORDS))
                .isInstanceOf(AiKeyRequiredException.class)
                .isNotInstanceOf(AiKeyException.class)
                .hasMessageContaining("Gemini API 키를 연결");
        assertThat(ai.generateIdea(IDEA).title()).isEqualTo("mock");
    }

    @Test
    void withUserKeyWordsUseThatKeyEvenWhenMockWordsAreOff() {
        header.set("AIzaSyUserKeyForTest_1234567890");
        RoutingAiClient ai = new RoutingAiClient(new Mock(), key -> new Named("user"), header::get, false);
        assertThat(ai.generateWords(WORDS)).containsExactly("user");
    }

    @Test
    void withServerKeyWordsUseTheServerEvenWhenMockWordsAreOff() {
        header.set(null);
        RoutingAiClient ai = new RoutingAiClient(new Named("server"), key -> new Named("user"), header::get, false);
        assertThat(ai.generateWords(WORDS)).containsExactly("server");
    }
}
