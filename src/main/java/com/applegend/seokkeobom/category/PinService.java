package com.applegend.seokkeobom.category;

import com.applegend.seokkeobom.common.ApiException;
import com.applegend.seokkeobom.session.SessionEventPublisher;
import com.applegend.seokkeobom.session.SessionService;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 팀 공용 단어 고정. 세션·분야마다 최대 3개이고, 바뀌면 참여자 모두에게 WORDS_PINNED 로 현재 고정 목록을 알린다.
 * 두 사람이 동시에 4번째 단어를 고정하지 못하도록 세션·분야별로 잠근다(서버 1대 기준, 단어 뻗기 잠금과 같은 방식).
 */
@Service
public class PinService {
    public static final int MAX_PINNED = 3;

    private final PinnedWordRepository pins;
    private final CatalogService catalog;
    private final SessionService sessions;
    private final SessionEventPublisher events;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public PinService(PinnedWordRepository pins, CatalogService catalog, SessionService sessions,
                      SessionEventPublisher events) {
        this.pins = pins;
        this.catalog = catalog;
        this.sessions = sessions;
        this.events = events;
    }

    public record PinRequest(String word) {}
    public record PinsResponse(Long categoryId, List<String> pinned) {}

    public PinsResponse pin(Long sessionId, Long categoryId, Long userId, String rawWord) {
        String word = requireWord(rawWord);
        requireWritable(sessionId, categoryId, userId);
        synchronized (lockOf(sessionId, categoryId)) {
            List<String> current = pinned(sessionId, categoryId);
            if (current.contains(word)) return new PinsResponse(categoryId, current); // 이미 고정됨: 그대로
            if (current.size() >= MAX_PINNED) {
                throw ApiException.conflict("TOO_MANY_PINNED",
                        "단어는 " + MAX_PINNED + "개까지 고정할 수 있어요. 기존 단어를 해제해 주세요.");
            }
            if (!catalog.wordPool(categoryId, sessionId).contains(word)) {
                throw ApiException.notFound("WORD_NOT_IN_TREE",
                        "'" + word + "'은(는) 이 세션 트리에 없는 단어예요. 트리를 새로고침해 주세요.");
            }
            pins.save(new PinnedWord(sessionId, categoryId, word, userId));
            return changed(sessionId, categoryId, userId, word, "PIN");
        }
    }

    public PinsResponse unpin(Long sessionId, Long categoryId, Long userId, String rawWord) {
        String word = requireWord(rawWord);
        requireWritable(sessionId, categoryId, userId);
        synchronized (lockOf(sessionId, categoryId)) {
            if (pins.deleteOne(sessionId, categoryId, word) == 0) {
                return new PinsResponse(categoryId, pinned(sessionId, categoryId)); // 이미 해제됨: 그대로
            }
            return changed(sessionId, categoryId, userId, word, "UNPIN");
        }
    }

    /** 현재 고정 목록 (고정한 순서) */
    public List<String> pinned(Long sessionId, Long categoryId) {
        if (sessionId == null) return List.of();
        return pins.findBySessionIdAndCategoryIdOrderByIdAsc(sessionId, categoryId).stream()
                .map(PinnedWord::getText).toList();
    }

    /** 트리 초기화 뒤: 남긴 단어만 고정으로 남기고 나머지 고정은 지운다. 남은 고정 목록을 돌려준다. */
    List<String> keepOnly(Long sessionId, Long categoryId, Collection<String> keptTexts) {
        synchronized (lockOf(sessionId, categoryId)) {
            if (keptTexts.isEmpty()) pins.deleteAll(sessionId, categoryId);
            else pins.deleteExcept(sessionId, categoryId, keptTexts);
            return pinned(sessionId, categoryId);
        }
    }

    private PinsResponse changed(Long sessionId, Long categoryId, Long userId, String word, String action) {
        List<String> now = pinned(sessionId, categoryId);
        events.publish(sessionId, SessionEventPublisher.WORDS_PINNED, Map.of(
                "categoryId", categoryId, "pinned", now, "word", word, "action", action, "byUserId", userId));
        return new PinsResponse(categoryId, now);
    }

    private void requireWritable(Long sessionId, Long categoryId, Long userId) {
        Long sessionOwnerId = sessions.requireActiveMemberAndTouch(sessionId, userId).getOwnerId();
        catalog.requireUsableCategory(categoryId, userId, sessionOwnerId);
    }

    private static String requireWord(String raw) {
        String word = raw == null ? "" : raw.strip();
        if (word.isEmpty()) throw ApiException.badRequest("WORD_REQUIRED", "고정할 단어가 없습니다.");
        return word;
    }

    private Object lockOf(Long sessionId, Long categoryId) {
        return locks.computeIfAbsent(sessionId + ":" + categoryId, k -> new Object());
    }
}
