package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.result.ResultDtos.PresenceInfo;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 결과물마다 지금 누가 어느 항목을 보거나 고치는 중인지 메모리에 잠깐 보관한다(저장하지 않는다).
 * 화면이 주기적으로 다시 알려 주지 않으면 {@link #TTL} 뒤에 사라져, 탭을 그냥 닫은 사람이 계속 '편집 중'으로 남지 않는다.
 * 서버가 한 대라는 전제다. 여러 대로 늘리면 서버마다 따로 갖게 되므로 공유 저장소가 필요하다.
 */
@Component
public class PresenceRegistry {
    public static final Duration TTL = Duration.ofSeconds(30);

    private record Entry(PresenceInfo info, Instant expiresAt) {}

    /** 결과물 ID → (사용자 ID → 상태) */
    private final Map<Long, Map<Long, Entry>> byResult = new ConcurrentHashMap<>();

    /** state 가 IDLE 이면 지운다. 그 밖에는 now 로부터 TTL 동안 유지한다. 저장한(또는 지운) 정보를 돌려준다. */
    public PresenceInfo update(Long resultId, Long userId, String name, String itemKey, String state, Integer cursor,
                               Instant now) {
        Instant expiresAt = now.plus(TTL);
        PresenceInfo info = new PresenceInfo(userId, name, resultId, itemKey, state, cursor, expiresAt.toString());
        if (PresenceMessages.IDLE.equals(state)) {
            Map<Long, Entry> users = byResult.get(resultId);
            if (users != null) users.remove(userId);
        } else {
            byResult.computeIfAbsent(resultId, k -> new ConcurrentHashMap<>()).put(userId, new Entry(info, expiresAt));
        }
        return info;
    }

    /** 아직 만료되지 않은 참여자 상태. 만료된 것은 이때 정리한다. */
    public List<PresenceInfo> active(Long resultId, Instant now) {
        Map<Long, Entry> users = byResult.get(resultId);
        if (users == null) return List.of();
        users.values().removeIf(e -> !e.expiresAt().isAfter(now));
        if (users.isEmpty()) byResult.remove(resultId, users);
        return users.values().stream().map(Entry::info).sorted(Comparator.comparing(PresenceInfo::userId)).toList();
    }
}
