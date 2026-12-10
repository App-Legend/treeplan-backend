package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

/** 같은 결과물을 여럿이 동시에 고칠 때: 항목별 수정 횟수로 덮어쓰기를 막고, 누가 어디를 보는지 알려 준다. */
class ResultCollaborationTest extends ApiTestSupport {
    @Autowired PresenceController presenceController;
    @Autowired PresenceRegistry presenceRegistry;

    /** 방장이 세션과 결과물을 만들고 팀원이 팀 코드로 들어온 상태 */
    private record Team(String owner, long ownerId, String member, long memberId, long sessionId, long resultId,
                        String firstKey, String secondKey) {}

    private Team team() throws Exception {
        JsonNode ownerSignup = signupFull(uniqueEmail());
        String owner = ownerSignup.get("accessToken").asText();
        JsonNode session = createSession(owner);
        long sessionId = session.get("sessionId").asLong();
        long category = categoryId(0);
        expandFirstRoot(owner, category, sessionId);
        long drawId = draw(owner, sessionId, category).get("drawId").asLong();
        JsonNode result = result(owner, idea(owner, drawId).get("ideaId").asLong());
        JsonNode memberSignup = signupFull(uniqueEmail());
        String member = memberSignup.get("accessToken").asText();
        join(member, session.get("teamCode").asText());
        return new Team(owner, ownerSignup.get("user").get("id").asLong(), member, memberSignup.get("user").get("id").asLong(),
                sessionId, result.get("resultId").asLong(), result.get("items").get(0).get("key").asText(),
                result.get("items").get(1).get("key").asText());
    }

    private static String edit(String key, String content, String baseVersionsJson) {
        return "{\"items\":{\"" + key + "\":\"" + content + "\"}" + (baseVersionsJson == null ? "" : ",\"baseVersions\":" + baseVersionsJson) + "}";
    }

    private JsonNode fetch(Team t) throws Exception {
        return json(perform(get("/results/" + t.resultId()), t.owner(), null, 200));
    }

    // ---------- 항목별 수정 횟수 ----------

    @Test
    void itemVersionsStartAtZeroAndGoUpForEachEditedItem() throws Exception {
        Team t = team();
        JsonNode before = fetch(t);
        assertThat(before.get("itemVersions").get(t.firstKey()).asInt()).isZero();
        assertThat(before.get("itemVersions").get(t.secondKey()).asInt()).isZero();

        JsonNode after = json(perform(patch("/results/" + t.resultId()), t.owner(), edit(t.firstKey(), "하나", null), 200));
        assertThat(after.get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(1);
        assertThat(after.get("itemVersions").get(t.secondKey()).asInt()).isZero();
        assertThat(fetch(t).get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(1);
    }

    @Test
    void staleVersionIsRejectedWithTheLatestContentAndNothingIsOverwritten() throws Exception {
        Team t = team();
        perform(patch("/results/" + t.resultId()), t.owner(), edit(t.firstKey(), "방장이 먼저", "{\"" + t.firstKey() + "\":0}"), 200);

        // 팀원은 아직 0번째 버전을 보고 있다
        var res = perform(patch("/results/" + t.resultId()), t.member(), edit(t.firstKey(), "팀원이 늦게", "{\"" + t.firstKey() + "\":0}"), 409);
        JsonNode body = json(res);
        assertThat(body.get("code").asText()).isEqualTo("STALE_VERSION");
        assertThat(body.get("data").get("staleItems").get(0).asText()).isEqualTo(t.firstKey());
        JsonNode latest = body.get("data").get("current");
        assertThat(latest.get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(1);
        assertThat(latest.get("items").get(0).get("content").asText()).isEqualTo("방장이 먼저");
        assertThat(fetch(t).get("items").get(0).get("content").asText()).isEqualTo("방장이 먼저");

        // 최신 버전을 보고 다시 저장하면 된다
        JsonNode retry = json(perform(patch("/results/" + t.resultId()), t.member(),
                edit(t.firstKey(), "팀원이 이어서", "{\"" + t.firstKey() + "\":1}"), 200));
        assertThat(retry.get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(2);
    }

    @Test
    void differentItemsCanBeEditedAtTheSameTimeEvenWithAnOldView() throws Exception {
        Team t = team();
        perform(patch("/results/" + t.resultId()), t.owner(), edit(t.firstKey(), "방장", "{\"" + t.firstKey() + "\":0}"), 200);
        // 팀원의 화면은 첫 항목이 오래됐지만 자기는 두 번째 항목만 고친다
        JsonNode ok = json(perform(patch("/results/" + t.resultId()), t.member(),
                edit(t.secondKey(), "팀원", "{\"" + t.secondKey() + "\":0,\"" + t.firstKey() + "\":0}"), 200));
        assertThat(ok.get("items").get(0).get("content").asText()).isEqualTo("방장");
        assertThat(ok.get("items").get(1).get("content").asText()).isEqualTo("팀원");
    }

    @Test
    void withoutBaseVersionsTheLastSaveWinsAsBefore() throws Exception {
        Team t = team();
        perform(patch("/results/" + t.resultId()), t.owner(), edit(t.firstKey(), "첫째", null), 200);
        JsonNode second = json(perform(patch("/results/" + t.resultId()), t.member(), edit(t.firstKey(), "둘째", null), 200));
        assertThat(second.get("items").get(0).get("content").asText()).isEqualTo("둘째");
        assertThat(second.get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(2);
    }

    @Test
    void whenTwoPeopleSaveTheSameItemAtOnceExactlyOneWins() throws Exception {
        Team t = team();
        String base = "{\"" + t.firstKey() + "\":0}";
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Callable<Integer>> jobs = new ArrayList<>();
        for (String token : new String[] {t.owner(), t.member()}) {
            jobs.add(() -> {
                go.await();
                return mvc.perform(patch("/results/" + t.resultId())
                                .header("Authorization", "Bearer " + token)
                                .contentType("application/json").content(edit(t.firstKey(), "동시 " + token.hashCode(), base)))
                        .andReturn().getResponse().getStatus();
            });
        }
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> job : jobs) futures.add(pool.submit(job));
        go.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) statuses.add(f.get(20, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(fetch(t).get("itemVersions").get(t.firstKey()).asInt()).isEqualTo(1);
    }

    @Test
    void regeneratingResetsTheVersionsSoAnOldViewIsRejected() throws Exception {
        Team t = team();
        perform(patch("/results/" + t.resultId()), t.owner(), edit(t.firstKey(), "고침", null), 200);
        json(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/results/" + t.resultId() + "/regenerate"),
                t.owner(), "{}", 200));
        assertThat(fetch(t).get("itemVersions").get(t.firstKey()).asInt()).isZero();
        perform(patch("/results/" + t.resultId()), t.member(), edit(t.firstKey(), "오래된 화면", "{\"" + t.firstKey() + "\":1}"), 409);
    }

    @Test
    void errorsWithoutExtraDataKeepTheirOldShape() throws Exception {
        Team t = team();
        JsonNode notFound = json(perform(get("/results/999999"), t.owner(), null, 404));
        assertThat(notFound.fieldNames()).toIterable().containsExactlyInAnyOrder("code", "message");
    }

    // ---------- 참여자 커서 ----------

    @Test
    void presenceIsSharedWithTeammatesAndExpires() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        presenceController.handle(t.sessionId(), t.ownerId(), new PresenceMessages.Message(t.resultId(), t.firstKey(), "EDITING", 7), now);
        presenceController.handle(t.sessionId(), t.memberId(), new PresenceMessages.Message(t.resultId(), t.secondKey(), "VIEWING", null), now);

        JsonNode list = json(perform(get("/results/" + t.resultId() + "/presence"), t.member(), null, 200));
        assertThat(list).hasSize(2);
        JsonNode owner = list.get(0).get("userId").asLong() == t.ownerId() ? list.get(0) : list.get(1);
        assertThat(owner.get("itemKey").asText()).isEqualTo(t.firstKey());
        assertThat(owner.get("state").asText()).isEqualTo("EDITING");
        assertThat(owner.get("cursor").asInt()).isEqualTo(7);
        assertThat(owner.get("name").asText()).isNotBlank();

        // 30초 안에 다시 알려 오지 않으면 사라진다
        assertThat(presenceRegistry.active(t.resultId(), now.plusSeconds(29))).hasSize(2);
        assertThat(presenceRegistry.active(t.resultId(), now.plusSeconds(31))).isEmpty();
    }

    @Test
    void idleRemovesThePresence() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        presenceController.handle(t.sessionId(), t.ownerId(), new PresenceMessages.Message(t.resultId(), t.firstKey(), "EDITING", 1), now);
        presenceController.handle(t.sessionId(), t.ownerId(), new PresenceMessages.Message(t.resultId(), null, "IDLE", null), now);
        assertThat(json(perform(get("/results/" + t.resultId() + "/presence"), t.owner(), null, 200))).isEmpty();
    }

    @Test
    void invalidPresenceMessagesAreIgnored() throws Exception {
        Team t = team();
        Instant now = Instant.now();
        Team other = team(); // 다른 세션의 결과물
        PresenceMessages.Message[] bad = {
                new PresenceMessages.Message(t.resultId(), t.firstKey(), "BOGUS", null),
                new PresenceMessages.Message(t.resultId(), t.firstKey(), "EDITING", -1),
                new PresenceMessages.Message(t.resultId(), t.firstKey(), "EDITING", 999999),
                new PresenceMessages.Message(t.resultId(), "k".repeat(41), "EDITING", 1),
                new PresenceMessages.Message(null, t.firstKey(), "EDITING", 1),
                new PresenceMessages.Message(999999L, t.firstKey(), "EDITING", 1),
                new PresenceMessages.Message(other.resultId(), t.firstKey(), "EDITING", 1), // 이 세션의 결과물이 아님
                null};
        for (PresenceMessages.Message m : bad) presenceController.handle(t.sessionId(), t.ownerId(), m, now);
        assertThat(presenceRegistry.active(t.resultId(), now)).isEmpty();
        assertThat(presenceRegistry.active(other.resultId(), now)).isEmpty();
    }

    @Test
    void onlySessionMembersCanSeeWhoIsEditing() throws Exception {
        Team t = team();
        perform(get("/results/" + t.resultId() + "/presence"), signup(), null, 403);
        perform(get("/results/" + t.resultId() + "/presence"), null, null, 401);
    }
}
