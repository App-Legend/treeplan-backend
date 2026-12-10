package com.applegend.seokkeobom.auth;

import com.applegend.seokkeobom.ApiTestSupport;
import com.applegend.seokkeobom.category.WordNodeRepository;
import com.applegend.seokkeobom.idea.IdeaRepository;
import com.applegend.seokkeobom.result.ResultRepository;
import com.applegend.seokkeobom.session.IdeaSessionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 마지막 활동 후 24시간이 지난 게스트의 작업만 지워지는지 확인한다. (시간은 now 를 앞당겨 흉내 낸다) */
class GuestCleanupJobTest extends ApiTestSupport {
    private static final Duration TWENTY_FIVE_HOURS = Duration.ofHours(25);

    @Autowired GuestCleanupJob job;
    @Autowired UserRepository users;
    @Autowired IdeaSessionRepository sessions;
    @Autowired WordNodeRepository wordNodes;
    @Autowired IdeaRepository ideas;
    @Autowired ResultRepository results;

    private record GuestWork(String token, long userId, long sessionId, long categoryId) {}

    /** 게스트가 세션을 만들고 트리를 뻗은 상태 */
    private GuestWork guestWork() throws Exception {
        JsonNode g = json(perform(post("/auth/guest"), null, null, 201));
        String token = g.get("accessToken").asText();
        long sessionId = createSession(token).get("sessionId").asLong();
        long category = categoryId(0);
        expandFirstRoot(token, category, sessionId);
        return new GuestWork(token, g.get("user").get("id").asLong(), sessionId, category);
    }

    @Test
    void deletesGuestWorkAfterTwentyFourHoursOfInactivity() throws Exception {
        GuestWork w = guestWork();
        assertThat(wordNodes.findByCategoryIdAndSessionIdOrderByIdAsc(w.categoryId(), w.sessionId())).isNotEmpty();

        int deleted = job.deleteExpiredGuests(Instant.now().plus(TWENTY_FIVE_HOURS));

        assertThat(deleted).isGreaterThanOrEqualTo(1);
        assertThat(users.existsById(w.userId())).isFalse();
        assertThat(sessions.existsById(w.sessionId())).isFalse();
        assertThat(wordNodes.findByCategoryIdAndSessionIdOrderByIdAsc(w.categoryId(), w.sessionId())).isEmpty();
    }

    @Test
    void deletesIdeasAndResultsOfTheGuestToo() throws Exception {
        String guestToken = json(perform(post("/auth/guest"), null, null, 201)).get("accessToken").asText();
        long sessionId = createSession(guestToken).get("sessionId").asLong();
        long category = categoryId(0);
        expandFirstRoot(guestToken, category, sessionId);
        long drawId = draw(guestToken, sessionId, category).get("drawId").asLong();
        long ideaId = idea(guestToken, drawId).get("ideaId").asLong();
        result(guestToken, ideaId);

        job.deleteExpiredGuests(Instant.now().plus(TWENTY_FIVE_HOURS));

        assertThat(sessions.existsById(sessionId)).isFalse();
        assertThat(ideas.existsById(ideaId)).isFalse();
        assertThat(results.findByIdeaId(ideaId)).isEmpty();
    }

    @Test
    void keepsGuestsWhoWereActiveWithinTwentyFourHours() throws Exception {
        GuestWork w = guestWork();

        int deleted = job.deleteExpiredGuests(Instant.now().plus(Duration.ofHours(23)));

        assertThat(deleted).isZero();
        assertThat(users.existsById(w.userId())).isTrue();
        assertThat(sessions.existsById(w.sessionId())).isTrue();
    }

    @Test
    void neverDeletesRegularAccounts() throws Exception {
        JsonNode signup = signupFull(uniqueEmail());
        long userId = signup.get("user").get("id").asLong();
        String token = signup.get("accessToken").asText();
        long sessionId = createSession(token).get("sessionId").asLong();

        job.deleteExpiredGuests(Instant.now().plus(TWENTY_FIVE_HOURS));

        assertThat(users.existsById(userId)).isTrue();
        assertThat(sessions.existsById(sessionId)).isTrue();
    }

    @Test
    void workMovedToAnAccountByLoginSurvivesWhileTheEmptyGuestIsRemoved() throws Exception {
        GuestWork w = guestWork();
        // 게스트 토큰을 함께 보내 가입하면 게스트의 세션이 새 계정으로 옮겨진다
        JsonNode signup = json(perform(post("/auth/signup"), w.token(),
                "{\"email\":\"" + uniqueEmail() + "\",\"password\":\"" + PASSWORD + "\",\"name\":\"가입자\"}", 201));
        long accountId = signup.get("user").get("id").asLong();

        job.deleteExpiredGuests(Instant.now().plus(TWENTY_FIVE_HOURS));

        assertThat(users.existsById(accountId)).isTrue();
        assertThat(sessions.existsById(w.sessionId())).isTrue();
        assertThat(wordNodes.findByCategoryIdAndSessionIdOrderByIdAsc(w.categoryId(), w.sessionId())).isNotEmpty();
        assertThat(users.existsById(w.userId())).isFalse();
    }
}
