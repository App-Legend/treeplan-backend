package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.testsize.LargeTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Large: 실제 포트에서 STOMP(WebSocket)로 두 사용자가 접속해, 참여자 커서와 결과물 수정이 새로고침 없이 전달되는지 확인한다.
 * 다른 테스트와 DB 가 섞이지 않게 H2 이름을 따로 쓴다.
 */
@LargeTest
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:realtime;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.realtime.offline-grace=PT0.3S",
})
class RealtimeEditingLargeTest {
    private static final String PASSWORD = "abcd1234";

    @LocalServerPort int port;
    @Autowired TestRestTemplate rest;

    private final List<StompSession> sessions = new ArrayList<>();
    private final List<WebSocketStompClient> clients = new ArrayList<>();

    @AfterEach
    void disconnect() {
        sessions.forEach(s -> {
            if (s.isConnected()) s.disconnect();
        });
        clients.forEach(WebSocketStompClient::stop);
    }

    private JsonNode call(HttpMethod method, String path, String token, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return rest.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class).getBody();
    }

    private record User(String token, long id) {}

    private User signup() {
        JsonNode r = call(HttpMethod.POST, "/auth/signup", null, "{\"email\":\"" + UUID.randomUUID().toString().substring(0, 12)
                + "@test.com\",\"password\":\"" + PASSWORD + "\",\"name\":\"사용자\"}");
        return new User(r.get("accessToken").asText(), r.get("user").get("id").asLong());
    }

    private StompSession connect(String token) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        clients.add(client);
        StompHeaders connect = new StompHeaders();
        connect.add("Authorization", "Bearer " + token);
        StompSession session = client.connectAsync("ws://localhost:" + port + "/api/ws", new WebSocketHttpHeaders(), connect,
                new StompSessionHandlerAdapter() {}).get(10, TimeUnit.SECONDS);
        sessions.add(session);
        return session;
    }

    private BlockingQueue<Map<?, ?>> subscribe(StompSession session, long sessionId) {
        BlockingQueue<Map<?, ?>> events = new LinkedBlockingQueue<>();
        session.subscribe("/topic/sessions/" + sessionId + "/events", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                events.add((Map<?, ?>) payload);
            }
        });
        return events;
    }

    /** type 이 맞는 이벤트가 올 때까지 기다린다 (다른 종류의 이벤트는 건너뛴다) */
    private static Map<?, ?> next(BlockingQueue<Map<?, ?>> events, String type, long seconds) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < end) {
            Map<?, ?> e = events.poll(200, TimeUnit.MILLISECONDS);
            if (e != null && type.equals(e.get("type"))) return e;
        }
        return null;
    }

    private record Scene(User owner, User member, long sessionId, long resultId, String firstKey) {}

    private Scene scene() {
        User owner = signup();
        JsonNode session = call(HttpMethod.POST, "/sessions", owner.token(), "{\"name\":\"실시간\"}");
        long sessionId = session.get("sessionId").asLong();
        long categoryId = call(HttpMethod.GET, "/categories", null, null).get(0).get("id").asLong();
        long rootId = call(HttpMethod.GET, "/categories/" + categoryId + "/words?sessionId=" + sessionId, owner.token(), null)
                .get("groups").get(0).get("id").asLong();
        call(HttpMethod.POST, "/words/" + rootId + "/expand", owner.token(), "{\"sessionId\":" + sessionId + "}");
        long drawId = call(HttpMethod.POST, "/sessions/" + sessionId + "/draws", owner.token(), "{\"categoryIds\":[" + categoryId + "]}")
                .get("drawId").asLong();
        long ideaId = call(HttpMethod.POST, "/draws/" + drawId + "/idea", owner.token(), null).get("ideaId").asLong();
        JsonNode result = call(HttpMethod.POST, "/ideas/" + ideaId + "/result", owner.token(), null);
        User member = signup();
        call(HttpMethod.POST, "/sessions/join", member.token(), "{\"teamCode\":\"" + session.get("teamCode").asText() + "\"}");
        return new Scene(owner, member, sessionId, result.get("resultId").asLong(), result.get("items").get(0).get("key").asText());
    }

    @Test
    void teammatesSeeEachOthersCursorAndEditsWithoutReloading() throws Exception {
        Scene s = scene();
        StompSession ownerWs = connect(s.owner().token());
        StompSession memberWs = connect(s.member().token());
        BlockingQueue<Map<?, ?>> memberEvents = subscribe(memberWs, s.sessionId());
        subscribe(ownerWs, s.sessionId());

        // 구독이 자리 잡을 때까지 커서를 다시 보내며 기다린다
        Map<?, ?> presence = null;
        for (int i = 0; i < 20 && presence == null; i++) {
            ownerWs.send("/app/sessions/" + s.sessionId() + "/presence",
                    new PresenceMessages.Message(s.resultId(), s.firstKey(), "EDITING", 5));
            presence = next(memberEvents, "PRESENCE", 1);
        }
        assertThat(presence).as("팀원이 방장의 커서 이벤트를 받는다").isNotNull();
        Map<?, ?> data = (Map<?, ?>) presence.get("data");
        assertThat(((Number) data.get("userId")).longValue()).isEqualTo(s.owner().id());
        assertThat(data.get("itemKey")).isEqualTo(s.firstKey());
        assertThat(data.get("state")).isEqualTo("EDITING");
        assertThat(((Number) data.get("cursor")).intValue()).isEqualTo(5);

        // 방장이 항목을 고치면 팀원에게 수정 알림이 간다
        call(HttpMethod.PATCH, "/results/" + s.resultId(), s.owner().token(),
                "{\"items\":{\"" + s.firstKey() + "\":\"실시간으로 고침\"},\"baseVersions\":{\"" + s.firstKey() + "\":0}}");
        Map<?, ?> updated = next(memberEvents, "RESULT_UPDATED", 10);
        assertThat(updated).as("팀원이 수정 알림을 받는다").isNotNull();
        Map<?, ?> changed = (Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) updated.get("data")).get("items")).get(s.firstKey());
        assertThat(changed.get("content")).isEqualTo("실시간으로 고침");
        assertThat(((Number) changed.get("version")).intValue()).isEqualTo(1);
        assertThat(((Number) ((Map<?, ?>) updated.get("data")).get("byUserId")).longValue()).isEqualTo(s.owner().id());
    }

    @Test
    void teammatesSeeWhoIsOnlineAndWhoClosedTheTab() throws Exception {
        Scene s = scene();
        StompSession ownerWs = connect(s.owner().token());
        BlockingQueue<Map<?, ?>> ownerEvents = subscribe(ownerWs, s.sessionId());
        // 방장의 구독이 서버에 자리 잡을 때까지 기다린다 (온라인으로 잡히면 구독이 처리된 것)
        for (int i = 0; i < 50 && !memberOnline(s, s.owner()); i++) Thread.sleep(100);
        assertThat(memberOnline(s, s.owner())).as("세션 화면에 들어온 방장은 온라인").isTrue();
        assertThat(memberOnline(s, s.member())).as("아직 접속하지 않은 팀원은 오프라인").isFalse();

        StompSession memberWs = connect(s.member().token());
        subscribe(memberWs, s.sessionId());
        Map<?, ?> online = nextAbout(ownerEvents, "MEMBER_ONLINE", s.member().id(), 5);
        assertThat(online).as("팀원이 세션 화면에 들어오면 온라인 알림").isNotNull();
        assertThat(((Number) ((Map<?, ?>) online.get("data")).get("userId")).longValue()).isEqualTo(s.member().id());
        assertThat(memberOnline(s, s.member())).isTrue();

        memberWs.disconnect();
        Map<?, ?> offline = nextAbout(ownerEvents, "MEMBER_OFFLINE", s.member().id(), 5);
        assertThat(offline).as("팀원이 탭을 닫으면 잠시 뒤 오프라인 알림").isNotNull();
        assertThat(((Number) ((Map<?, ?>) offline.get("data")).get("userId")).longValue()).isEqualTo(s.member().id());
        assertThat(memberOnline(s, s.member())).isFalse();
        assertThat(memberOnline(s, s.owner())).as("남아 있는 방장은 온라인").isTrue();
    }

    /** type 이 맞고 data.userId 가 그 사람인 이벤트 (방장 자신의 온라인 알림 등은 건너뛴다) */
    private static Map<?, ?> nextAbout(BlockingQueue<Map<?, ?>> events, String type, long userId, long seconds)
            throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < end) {
            Map<?, ?> e = next(events, type, 1);
            if (e != null && ((Number) ((Map<?, ?>) e.get("data")).get("userId")).longValue() == userId) return e;
        }
        return null;
    }

    /** 참여자 목록 API 에서 그 사람의 online 값 */
    private boolean memberOnline(Scene s, User who) {
        for (JsonNode m : call(HttpMethod.GET, "/sessions/" + s.sessionId(), s.owner().token(), null).get("members")) {
            if (m.get("userId").asLong() == who.id()) return m.get("online").asBoolean();
        }
        throw new AssertionError("참여자 목록에 없음");
    }

    @Test
    void outsidersCannotSendCursorsToASession() throws Exception {
        Scene s = scene();
        StompSession memberWs = connect(s.member().token());
        BlockingQueue<Map<?, ?>> memberEvents = subscribe(memberWs, s.sessionId());
        StompSession outsiderWs = connect(signup().token());

        for (int i = 0; i < 3; i++) {
            if (!outsiderWs.isConnected()) break;
            outsiderWs.send("/app/sessions/" + s.sessionId() + "/presence",
                    new PresenceMessages.Message(s.resultId(), s.firstKey(), "EDITING", 1));
            Thread.sleep(300);
        }
        assertThat(next(memberEvents, "PRESENCE", 2)).as("참여자가 아니면 커서를 보낼 수 없다").isNull();
    }
}
