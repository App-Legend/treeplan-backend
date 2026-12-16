package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.result.ResultDtos.PresenceInfo;
import com.applegend.seokkeobom.result.ResultDtos.WordPresenceInfo;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 지금 누가 어디를 보거나 고치는 중인지 메모리에 잠깐 보관한다(저장하지 않는다).
 * 결과물 화면은 결과물마다 항목·커서를, 단어 트리는 세션마다 분야·단어를 따로 둔다.
 * 화면이 주기적으로 다시 알려 주지 않으면 {@link #TTL} 뒤에 사라져, 탭을 그냥 닫은 사람이 계속 '편집 중'으로 남지 않는다.
 * 서버가 한 대라는 전제다. 여러 대로 늘리면 서버마다 따로 갖게 되므로 공유 저장소가 필요하다.
 */
@Component
public class PresenceRegistry {
    public static final Duration TTL = Duration.ofSeconds(30);

    private record Entry<T>(T info, Instant expiresAt) {}

    /** 결과물 ID → (사용자 ID → 상태) */
    private final Map<Long, Map<Long, Entry<PresenceInfo>>> byResult = new ConcurrentHashMap<>();
    /** 세션 ID → (사용자 ID → 단어 트리 상태). 한 사람은 한 번에 한 분야 트리만 본다. */
    private final Map<Long, Map<Long, Entry<WordPresenceInfo>>> bySession = new ConcurrentHashMap<>();

    /** state 가 IDLE 이면 지운다. 그 밖에는 now 로부터 TTL 동안 유지한다. 저장한(또는 지운) 정보를 돌려준다. */
    public PresenceInfo update(Long resultId, Long userId, String name, String itemKey, String state, Integer cursor,
                               Instant now) {
        Instant expiresAt = now.plus(TTL);
        PresenceInfo info = new PresenceInfo(userId, name, resultId, itemKey, state, cursor, expiresAt.toString());
        put(byResult, resultId, userId, state, new Entry<>(info, expiresAt));
        return info;
    }

    /** 단어 트리 상태. 규칙은 {@link #update} 와 같다. */
    public WordPresenceInfo updateWord(Long sessionId, Long userId, String name, Long categoryId, Long wordId,
                                       String word, String state, Instant now) {
        Instant expiresAt = now.plus(TTL);
        WordPresenceInfo info = new WordPresenceInfo(userId, name, categoryId, wordId, word, state, expiresAt.toString());
        put(bySession, sessionId, userId, state, new Entry<>(info, expiresAt));
        return info;
    }

    /** 아직 만료되지 않은 참여자 상태. 만료된 것은 이때 정리한다. */
    public List<PresenceInfo> active(Long resultId, Instant now) {
        return active(byResult, resultId, now).stream()
                .sorted(Comparator.comparing(PresenceInfo::userId)).toList();
    }

    /** 이 세션에서 지금 그 분야 트리를 보고 있는 참여자 */
    public List<WordPresenceInfo> activeWords(Long sessionId, Long categoryId, Instant now) {
        return active(bySession, sessionId, now).stream()
                .filter(i -> Objects.equals(i.categoryId(), categoryId))
                .sorted(Comparator.comparing(WordPresenceInfo::userId)).toList();
    }

    private static <T> void put(Map<Long, Map<Long, Entry<T>>> map, Long key, Long userId, String state, Entry<T> entry) {
        if (PresenceMessages.IDLE.equals(state)) {
            Map<Long, Entry<T>> users = map.get(key);
            if (users != null) users.remove(userId);
        } else {
            map.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(userId, entry);
        }
    }

    private static <T> List<T> active(Map<Long, Map<Long, Entry<T>>> map, Long key, Instant now) {
        Map<Long, Entry<T>> users = map.get(key);
        if (users == null) return List.of();
        users.values().removeIf(e -> !e.expiresAt().isAfter(now));
        if (users.isEmpty()) map.remove(key, users);
        return users.values().stream().map(Entry::info).toList();
    }
}
