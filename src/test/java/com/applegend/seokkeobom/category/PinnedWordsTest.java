package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.ApiTestSupport;
import com.applegend.seokkeobom.session.SessionEventPublisher;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 팀 공용 단어 고정: /sessions/{sessionId}/categories/{categoryId}/pins, 트리 응답의 pinned, 초기화와의 관계 */
class PinnedWordsTest extends ApiTestSupport {

    @MockitoSpyBean
    SessionEventPublisher events;

    private record Team(String owner, String member, long sessionId, long categoryId, List<String> words) {}

    /** 방장·팀원 2명이 한 세션에 있고, 트리에 단어가 6개(뿌리 2개에서 3개씩) 있다 */
    private Team team() throws Exception {
        String owner = signup();
        JsonNode session = createSession(owner);
        long sessionId = session.get("sessionId").asLong();
        String member = signup();
        join(member, session.get("teamCode").asText());
        long cat = categoryId(0);
        List<String> words = new ArrayList<>();
        JsonNode groups = tree(owner, cat, sessionId).get("groups");
        for (int i = 0; i < 2; i++) {
            long rootId = groups.get(i).get("id").asLong();
            json(perform(post("/words/" + rootId + "/expand"), owner, "{\"sessionId\":" + sessionId + "}", 200))
                    .get("words").forEach(w -> words.add(w.get("text").asText()));
        }
        return new Team(owner, member, sessionId, cat, words);
    }

    private String pinsUrl(Team t) {
        return "/sessions/" + t.sessionId() + "/categories/" + t.categoryId() + "/pins";
    }

    private JsonNode pin(Team t, String token, String word, int expected) throws Exception {
        return json(perform(post(pinsUrl(t)), token, om.writeValueAsString(Map.of("word", word)), expected));
    }

    private JsonNode unpin(Team t, String token, String word) throws Exception {
        return json(perform(delete(pinsUrl(t)).param("word", word), token, null, 200));
    }

    private List<String> pinnedInTree(Team t, String token) throws Exception {
        List<String> out = new ArrayList<>();
        tree(token, t.categoryId(), t.sessionId()).get("pinned").forEach(n -> out.add(n.asText()));
        return out;
    }

    @Test
    void pinByOneMemberIsVisibleToTheOtherAndNotified() throws Exception {
        Team t = team();
        String word = t.words().get(0);

        JsonNode r = pin(t, t.owner(), word, 200);
        assertThat(r.get("pinned")).hasSize(1);
        assertThat(r.get("pinned").get(0).asText()).isEqualTo(word);
        // 팀원이 트리를 열면 같은 고정이 보인다
        assertThat(pinnedInTree(t, t.member())).containsExactly(word);
        // 팀원에게 실시간으로 현재 고정 목록을 알린다
        verify(events).publish(eq(t.sessionId()), eq(SessionEventPublisher.WORDS_PINNED),
                argThat(d -> List.of(word).equals(d.get("pinned")) && "PIN".equals(d.get("action"))));

        // 다른 사람이 고정한 단어도 누구나 해제할 수 있다
        assertThat(unpin(t, t.member(), word).get("pinned")).isEmpty();
        assertThat(pinnedInTree(t, t.owner())).isEmpty();
        verify(events).publish(eq(t.sessionId()), eq(SessionEventPublisher.WORDS_PINNED),
                argThat(d -> List.of().equals(d.get("pinned")) && "UNPIN".equals(d.get("action"))));
    }

    @Test
    void pinIsLimitedToThreeAcrossTheTeamAndIdempotent() throws Exception {
        Team t = team();
        pin(t, t.owner(), t.words().get(0), 200);
        pin(t, t.member(), t.words().get(1), 200);
        // 같은 단어를 다시 고정해도 늘지 않는다
        assertThat(pin(t, t.owner(), t.words().get(1), 200).get("pinned")).hasSize(2);
        pin(t, t.owner(), t.words().get(2), 200);

        assertThat(code(perform(post(pinsUrl(t)), t.member(),
                om.writeValueAsString(Map.of("word", t.words().get(3))), 409))).isEqualTo("TOO_MANY_PINNED");
        assertThat(pinnedInTree(t, t.member())).containsExactly(t.words().get(0), t.words().get(1), t.words().get(2));
        // 이미 풀린 단어를 해제해도 오류가 아니다
        assertThat(unpin(t, t.owner(), t.words().get(4)).get("pinned")).hasSize(3);
    }

    @Test
    void pinRejectsWordsNotInTreeBlankWordsAndOutsiders() throws Exception {
        Team t = team();
        assertThat(code(perform(post(pinsUrl(t)), t.owner(), om.writeValueAsString(Map.of("word", "트리에없는단어")), 404)))
                .isEqualTo("WORD_NOT_IN_TREE");
        assertThat(code(perform(post(pinsUrl(t)), t.owner(), om.writeValueAsString(Map.of("word", "  ")), 400)))
                .isEqualTo("WORD_REQUIRED");
        perform(post(pinsUrl(t)), signup(), om.writeValueAsString(Map.of("word", t.words().get(0))), 403);
        perform(post(pinsUrl(t)), null, om.writeValueAsString(Map.of("word", t.words().get(0))), 401);
    }

    @Test
    void resetWithKeepPinnedKeepsTheTeamsPinsEvenIfAnotherMemberResets() throws Exception {
        Team t = team();
        pin(t, t.owner(), t.words().get(0), 200);
        pin(t, t.owner(), t.words().get(3), 200);

        // 고정하지 않은 팀원이 '고정한 단어는 남기기'로 초기화해도 방장이 고정한 단어가 남는다
        JsonNode r = json(perform(delete("/sessions/" + t.sessionId() + "/categories/" + t.categoryId() + "/words")
                .param("keepPinned", "true"), t.member(), null, 200));
        assertThat(r.get("kept")).hasSize(2);
        assertThat(r.get("pinned")).hasSize(2);
        assertThat(tree(t.owner(), t.categoryId(), t.sessionId()).get("wordCount").asInt()).isEqualTo(2);
        assertThat(pinnedInTree(t, t.owner())).containsExactlyInAnyOrder(t.words().get(0), t.words().get(3));
    }

    @Test
    void resetWithoutKeepingClearsPins() throws Exception {
        Team t = team();
        pin(t, t.owner(), t.words().get(0), 200);
        pin(t, t.owner(), t.words().get(1), 200);

        // keep 으로 하나만 남기면 그 단어의 고정만 남는다
        JsonNode r = json(perform(delete("/sessions/" + t.sessionId() + "/categories/" + t.categoryId() + "/words")
                .param("keep", t.words().get(1)), t.owner(), null, 200));
        assertThat(r.get("pinned")).hasSize(1);
        assertThat(pinnedInTree(t, t.member())).containsExactly(t.words().get(1));

        // 모두 지우면 고정도 모두 풀린다
        json(perform(delete("/sessions/" + t.sessionId() + "/categories/" + t.categoryId() + "/words"),
                t.owner(), null, 200));
        assertThat(pinnedInTree(t, t.member())).isEmpty();
    }
}
