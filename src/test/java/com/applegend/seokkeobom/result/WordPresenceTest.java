package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.ApiTestSupport;
import com.applegend.seokkeobom.session.SessionEventPublisher;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** 단어 트리에서 팀원이 어느 분야·단어를 보고 있는지 알려 준다 (결과물 커서와 같은 통로, scope 로 구분). */
class WordPresenceTest extends ApiTestSupport {
    @Autowired PresenceController presenceController;
    @Autowired PresenceRegistry presenceRegistry;
    @MockitoSpyBean SessionEventPublisher events;

    @AfterEach
    void resetSpy() {
        clearInvocations(events);
    }

    /** 방장이 세션을 만들어 첫 분야에서 단어를 뻗고, 팀원이 들어온 상태 */
    private record Team(String owner, long ownerId, String member, long memberId, long sessionId, long categoryId,
                        long rootId, long wordId, String word) {}

    private Team team() throws Exception {
        JsonNode ownerSignup = signupFull(uniqueEmail());
        String owner = ownerSignup.get("accessToken").asText();
        JsonNode session = createSession(owner);
        long sessionId = session.get("sessionId").asLong();
        long category = categoryId(0);
        JsonNode expanded = expandFirstRoot(owner, category, sessionId);
        JsonNode first = expanded.get("words").get(0);
        JsonNode memberSignup = signupFull(uniqueEmail());
        String member = memberSignup.get("accessToken").asText();
        join(member, session.get("teamCode").asText());
        return new Team(owner, ownerSignup.get("user").get("id").asLong(), member,
                memberSignup.get("user").get("id").asLong(), sessionId, category, expanded.get("rootId").asLong(),
                first.get("id").asLong(), first.get("text").asText());
    }

    private String presenceUrl(Team t, long categoryId) {
        return "/sessions/" + t.sessionId() + "/categories/" + categoryId + "/presence";
    }

    @Test
    void teammatesSeeWhichWordSomeoneIsLookingAtAndItExpires() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        presenceController.handle(t.sessionId(), t.ownerId(),
                PresenceMessages.Message.word(t.categoryId(), t.wordId(), "VIEWING"), now);
        presenceController.handle(t.sessionId(), t.memberId(),
                PresenceMessages.Message.word(t.categoryId(), null, "VIEWING"), now);

        JsonNode list = json(perform(get(presenceUrl(t, t.categoryId())), t.member(), null, 200));
        assertThat(list).hasSize(2);
        JsonNode owner = list.get(0).get("userId").asLong() == t.ownerId() ? list.get(0) : list.get(1);
        assertThat(owner.get("wordId").asLong()).isEqualTo(t.wordId());
        assertThat(owner.get("word").asText()).isEqualTo(t.word());
        assertThat(owner.get("categoryId").asLong()).isEqualTo(t.categoryId());
        assertThat(owner.get("state").asText()).isEqualTo("VIEWING");
        assertThat(owner.get("name").asText()).isNotBlank();

        // 팀원 모두에게 scope=WORD 로 알린다
        verify(events).publish(eq(t.sessionId()), eq(SessionEventPublisher.PRESENCE), argThat(data ->
                PresenceMessages.SCOPE_WORD.equals(data.get("scope")) && t.word().equals(data.get("word"))
                        && Long.valueOf(t.wordId()).equals(data.get("wordId"))));

        // 다른 분야 트리 목록에는 나오지 않는다
        assertThat(json(perform(get(presenceUrl(t, categoryId(1))), t.member(), null, 200))).isEmpty();

        // 30초 안에 다시 알려 오지 않으면 사라진다
        assertThat(presenceRegistry.activeWords(t.sessionId(), t.categoryId(), now.plusSeconds(29))).hasSize(2);
        assertThat(presenceRegistry.activeWords(t.sessionId(), t.categoryId(), now.plusSeconds(31))).isEmpty();
    }

    @Test
    void sharedRootWordsCanBePointedAtToo() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        presenceController.handle(t.sessionId(), t.memberId(),
                PresenceMessages.Message.word(t.categoryId(), t.rootId(), "EDITING"), now);
        assertThat(presenceRegistry.activeWords(t.sessionId(), t.categoryId(), now))
                .singleElement().satisfies(p -> {
                    assertThat(p.wordId()).isEqualTo(t.rootId());
                    assertThat(p.state()).isEqualTo("EDITING");
                });
    }

    @Test
    void movingToAnotherCategoryOrIdleReplacesThePreviousPlace() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        long otherCategory = categoryId(1);
        presenceController.handle(t.sessionId(), t.ownerId(),
                PresenceMessages.Message.word(t.categoryId(), t.wordId(), "VIEWING"), now);
        presenceController.handle(t.sessionId(), t.ownerId(),
                PresenceMessages.Message.word(otherCategory, null, "VIEWING"), now);
        assertThat(presenceRegistry.activeWords(t.sessionId(), t.categoryId(), now)).isEmpty();
        assertThat(presenceRegistry.activeWords(t.sessionId(), otherCategory, now)).hasSize(1);

        presenceController.handle(t.sessionId(), t.ownerId(),
                PresenceMessages.Message.word(otherCategory, null, "IDLE"), now);
        assertThat(presenceRegistry.activeWords(t.sessionId(), otherCategory, now)).isEmpty();
    }

    @Test
    void wordsFromAnotherCategoryOrSessionAreIgnored() throws Exception {
        Team t = team();
        Team other = team(); // 다른 세션에서 뻗은 단어
        Instant now = Instant.now();
        clearInvocations(events);
        PresenceMessages.Message[] bad = {
                PresenceMessages.Message.word(t.categoryId(), other.wordId(), "VIEWING"), // 다른 세션의 단어
                PresenceMessages.Message.word(categoryId(1), t.wordId(), "VIEWING"),      // 다른 분야의 단어
                PresenceMessages.Message.word(t.categoryId(), 999999L, "VIEWING"),        // 없는 단어
                PresenceMessages.Message.word(999999L, null, "VIEWING"),                  // 없는 분야
                PresenceMessages.Message.word(t.categoryId(), t.wordId(), "BOGUS"),
                PresenceMessages.Message.word(t.categoryId(), t.wordId(), null)};
        for (PresenceMessages.Message m : bad) presenceController.handle(t.sessionId(), t.ownerId(), m, now);
        assertThat(presenceRegistry.activeWords(t.sessionId(), t.categoryId(), now)).isEmpty();
        assertThat(presenceRegistry.activeWords(t.sessionId(), categoryId(1), now)).isEmpty();
        verify(events, never()).publish(eq(t.sessionId()), eq(SessionEventPublisher.PRESENCE), any());
    }

    @Test
    void resultPresenceEventsAreMarkedAsResultScope() throws Exception {
        // 결과물 커서는 그대로 동작하고, 화면이 구분할 수 있게 scope=RESULT 를 붙인다
        JsonNode ownerSignup = signupFull(uniqueEmail());
        String owner = ownerSignup.get("accessToken").asText();
        long ownerId = ownerSignup.get("user").get("id").asLong();
        long sessionId = createSession(owner).get("sessionId").asLong();
        long category = categoryId(0);
        expandFirstRoot(owner, category, sessionId);
        long drawId = draw(owner, sessionId, category).get("drawId").asLong();
        long resultId = result(owner, idea(owner, drawId).get("ideaId").asLong()).get("resultId").asLong();

        presenceController.handle(sessionId, ownerId, new PresenceMessages.Message(resultId, null, "VIEWING", null),
                Instant.now());
        verify(events).publish(eq(sessionId), eq(SessionEventPublisher.PRESENCE), argThat((Map<String, Object> data) ->
                PresenceMessages.SCOPE_RESULT.equals(data.get("scope")) && Long.valueOf(resultId).equals(data.get("resultId"))));
    }

    @Test
    void onlySessionMembersCanSeeWhoIsInTheTree() throws Exception {
        Team t = team();
        perform(get(presenceUrl(t, t.categoryId())), signup(), null, 403);
        perform(get(presenceUrl(t, t.categoryId())), null, null, 401);
    }
}
