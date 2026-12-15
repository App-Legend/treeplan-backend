package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.auth.User;
import com.applegend.seokkeobom.auth.UserRepository;
import com.applegend.seokkeobom.category.CategoryRepository;
import com.applegend.seokkeobom.category.WordNode;
import com.applegend.seokkeobom.category.WordNodeRepository;
import com.applegend.seokkeobom.result.ResultDtos.PresenceInfo;
import com.applegend.seokkeobom.result.ResultDtos.WordPresenceInfo;
import com.applegend.seokkeobom.session.SessionEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 참여자 커서. 클라이언트가 /app/sessions/{sessionId}/presence 로 지금 보는 곳을 보내면 같은 세션 참여자 모두에게
 * PRESENCE 이벤트로 전달한다. 세션 참여자인지는 StompAuthInterceptor 가 이미 확인했다.
 * <ul>
 *   <li>결과물 화면: resultId + 항목 + 커서 위치 → data.scope = RESULT</li>
 *   <li>단어 트리: categoryId + (가리키는) wordId → data.scope = WORD</li>
 * </ul>
 */
@Controller
public class PresenceController {
    private static final Logger log = LoggerFactory.getLogger(PresenceController.class);

    private final PresenceRegistry registry;
    private final ResultRepository results;
    private final UserRepository users;
    private final CategoryRepository categories;
    private final WordNodeRepository words;
    private final SessionEventPublisher events;

    public PresenceController(PresenceRegistry registry, ResultRepository results, UserRepository users,
                              CategoryRepository categories, WordNodeRepository words, SessionEventPublisher events) {
        this.registry = registry;
        this.results = results;
        this.users = users;
        this.categories = categories;
        this.words = words;
        this.events = events;
    }

    @MessageMapping("/sessions/{sessionId}/presence")
    public void presence(@DestinationVariable Long sessionId, PresenceMessages.Message message, Principal principal) {
        handle(sessionId, Long.valueOf(principal.getName()), message, Instant.now());
    }

    /** 잘못된 메시지는 조용히 버린다(커서 표시는 없어도 작업에 지장이 없다). */
    void handle(Long sessionId, Long userId, PresenceMessages.Message message, Instant now) {
        if (!PresenceMessages.isValid(message)) {
            log.debug("Ignored invalid presence message from user {}", userId);
            return;
        }
        if (message.isWord()) {
            handleWord(sessionId, userId, message, now);
            return;
        }
        boolean belongs = results.findById(message.resultId())
                .filter(r -> !r.isDeleted() && r.getSessionId().equals(sessionId)).isPresent();
        if (!belongs) return;
        String name = users.findById(userId).map(User::getName).orElse("팀원");
        PresenceInfo info = registry.update(message.resultId(), userId, name, message.itemKey(), message.state(),
                message.cursor(), now);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("scope", PresenceMessages.SCOPE_RESULT);
        data.put("userId", info.userId());
        data.put("name", info.name());
        data.put("resultId", info.resultId());
        data.put("itemKey", info.itemKey());
        data.put("state", info.state());
        data.put("cursor", info.cursor());
        data.put("expiresAt", info.expiresAt());
        events.publish(sessionId, SessionEventPublisher.PRESENCE, data);
    }

    /** 단어 트리: 그 분야가 있고, 단어가 있다면 그 분야의 공용 뿌리이거나 이 세션에서 뻗은 단어여야 한다 */
    private void handleWord(Long sessionId, Long userId, PresenceMessages.Message message, Instant now) {
        if (!categories.existsById(message.categoryId())) return;
        String word = null;
        if (message.wordId() != null) {
            Optional<WordNode> node = words.findById(message.wordId())
                    .filter(w -> Objects.equals(w.getCategoryId(), message.categoryId()))
                    .filter(w -> w.getSessionId() == null || w.getSessionId().equals(sessionId));
            if (node.isEmpty()) return;
            word = node.get().getText();
        }
        String name = users.findById(userId).map(User::getName).orElse("팀원");
        WordPresenceInfo info = registry.updateWord(sessionId, userId, name, message.categoryId(), message.wordId(),
                word, message.state(), now);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("scope", PresenceMessages.SCOPE_WORD);
        data.put("userId", info.userId());
        data.put("name", info.name());
        data.put("categoryId", info.categoryId());
        data.put("wordId", info.wordId());
        data.put("word", info.word());
        data.put("state", info.state());
        data.put("expiresAt", info.expiresAt());
        events.publish(sessionId, SessionEventPublisher.PRESENCE, data);
    }
}
