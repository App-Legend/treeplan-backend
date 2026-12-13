package com.applegend.seokkeobom.session;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 세션마다 지금 실시간 채널에 붙어 있는(온라인) 참여자를 메모리에 보관한다(저장하지 않는다).
 * 한 사람이 탭을 여러 개 열 수 있으므로 구독(연결) 단위로 세고, 마지막 구독이 끊겨야 오프라인 후보가 된다.
 * 새로고침처럼 잠깐 끊긴 경우를 위해, 오프라인 확정은 잠시 뒤 {@link #confirmOffline} 으로 따로 한다.
 * 서버가 한 대라는 전제다 ({@code PresenceRegistry} 와 같음).
 */
@Component
public class OnlineRegistry {
    /** 세션 ID + 사용자 ID */
    public record Member(Long sessionId, Long userId) {}

    /** 구독 키(웹소켓 연결 ID/구독 ID) → 누구의 구독인지 */
    private final Map<String, Member> bySubscription = new HashMap<>();
    /** 웹소켓 연결 ID → 그 연결의 구독 키들 (연결이 끊기면 한꺼번에 지우려고) */
    private final Map<String, Set<String>> byConnection = new HashMap<>();
    /** 참여자 → 살아 있는 구독 수 */
    private final Map<Member, Integer> counts = new HashMap<>();
    /** 온라인으로 알린 참여자 (오프라인 확정 전까지 남는다) */
    private final Set<Member> online = new HashSet<>();

    private static String key(String connectionId, String subscriptionId) {
        return connectionId + "/" + subscriptionId;
    }

    /** 세션 알림 구독이 생김. 이 사람이 새로 온라인이 됐으면 true (이미 온라인이면 false: 탭 추가·재접속) */
    public synchronized boolean subscribed(Long sessionId, Long userId, String connectionId, String subscriptionId) {
        String k = key(connectionId, subscriptionId);
        Member m = new Member(sessionId, userId);
        if (bySubscription.containsKey(k)) return false;
        bySubscription.put(k, m);
        byConnection.computeIfAbsent(connectionId, c -> new HashSet<>()).add(k);
        counts.merge(m, 1, Integer::sum);
        return online.add(m);
    }

    /** 구독 하나가 끝남. 그 때문에 남은 구독이 없어진 참여자(오프라인 후보)를 돌려준다 */
    public synchronized List<Member> unsubscribed(String connectionId, String subscriptionId) {
        String k = key(connectionId, subscriptionId);
        Set<String> keys = byConnection.get(connectionId);
        if (keys != null) {
            keys.remove(k);
            if (keys.isEmpty()) byConnection.remove(connectionId);
        }
        List<Member> dropped = new ArrayList<>();
        release(k, dropped);
        return dropped;
    }

    /** 웹소켓 연결이 끊김(탭 닫기 등). 그 연결의 구독을 모두 지우고 오프라인 후보를 돌려준다 */
    public synchronized List<Member> disconnected(String connectionId) {
        Set<String> keys = byConnection.remove(connectionId);
        List<Member> dropped = new ArrayList<>();
        if (keys != null) keys.forEach(k -> release(k, dropped));
        return dropped;
    }

    private void release(String k, List<Member> dropped) {
        Member m = bySubscription.remove(k);
        if (m == null) return;
        Integer left = counts.computeIfPresent(m, (x, n) -> n > 1 ? n - 1 : null);
        if (left == null && !dropped.contains(m)) dropped.add(m);
    }

    /** 기다린 뒤에도 다시 붙지 않았으면 오프라인으로 확정한다. 확정됐으면 true (그 사이 다시 붙었거나 이미 오프라인이면 false) */
    public synchronized boolean confirmOffline(Long sessionId, Long userId) {
        Member m = new Member(sessionId, userId);
        if (counts.containsKey(m)) return false;
        return online.remove(m);
    }

    public synchronized boolean isOnline(Long sessionId, Long userId) {
        return online.contains(new Member(sessionId, userId));
    }
}
