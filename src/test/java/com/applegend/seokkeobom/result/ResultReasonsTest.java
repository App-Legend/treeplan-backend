package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 결과물에 단어별 연결 이유와 개선 질문이 함께 담기는지 확인한다. (예시 AI 모드) */
class ResultReasonsTest extends ApiTestSupport {
    @Autowired ResultRepository results;

    private JsonNode newResult(Drawn d) throws Exception {
        long ideaId = idea(d.token(), d.drawId()).get("ideaId").asLong();
        return result(d.token(), ideaId);
    }

    @Test
    void resultHasAReasonForEachWordInOrderAndImprovementQuestions() throws Exception {
        JsonNode r = newResult(drawn());
        JsonNode words = r.get("words");
        JsonNode reasons = r.get("wordReasons");
        assertThat(reasons).hasSize(3);
        for (int i = 0; i < 3; i++) {
            assertThat(reasons.get(i).get("word").asText()).isEqualTo(words.get(i).asText());
            assertThat(reasons.get(i).get("reason").asText()).isNotBlank();
        }
        assertThat(r.get("improvementQuestions")).hasSizeBetween(2, 3);
        assertThat(r.get("improvementQuestions").get(0).asText()).isNotBlank();
        // 양식 항목에는 덧붙임이 섞이지 않는다
        r.get("items").forEach(item -> assertThat(item.get("key").asText()).doesNotStartWith("wordReason"));
    }

    @Test
    void reasonsAreKeptWhenTheBodyIsEditedAndRefilledOnRegeneration() throws Exception {
        Drawn d = drawn();
        JsonNode created = newResult(d);
        long id = created.get("resultId").asLong();

        JsonNode edited = json(perform(patch("/results/" + id), d.token(), "{\"items\":{\"concept\":\"직접 고친 콘셉트\"}}", 200));
        assertThat(edited.get("wordReasons")).hasSize(3);
        assertThat(edited.get("improvementQuestions")).isNotEmpty();

        JsonNode again = json(perform(post("/results/" + id + "/regenerate"), d.token(), "{\"feedback\":\"더 구체적으로\"}", 200));
        assertThat(again.get("wordReasons")).hasSize(3);
        assertThat(again.get("improvementQuestions")).isNotEmpty();
    }

    @Test
    void resultsMadeBeforeThisFeatureStillOpenWithEmptyLists() throws Exception {
        Drawn d = drawn();
        long id = newResult(d).get("resultId").asLong();
        Result stored = results.findById(id).orElseThrow();
        stored.succeed(stored.getBodyJson(), null); // 예전에 만든 결과물처럼 덧붙임이 없는 상태
        results.save(stored);

        JsonNode r = json(perform(get("/results/" + id), d.token(), null, 200));
        assertThat(r.get("wordReasons")).isEmpty();
        assertThat(r.get("improvementQuestions")).isEmpty();
        assertThat(r.get("items")).isNotEmpty();
    }

    @Test
    void exportsIncludeTheReasonsAndQuestions() throws Exception {
        Drawn d = drawn();
        JsonNode r = newResult(d);
        long id = r.get("resultId").asLong();
        String firstWord = r.get("words").get(0).asText();

        for (String format : new String[] {"md", "txt"}) {
            String text = perform(get("/results/" + id + "/export").param("format", format), d.token(), null, 200)
                    .getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(text).contains("단어별 연결 이유").contains("더 생각해 볼 질문").contains(firstWord);
        }
    }
}
