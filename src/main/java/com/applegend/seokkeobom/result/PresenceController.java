package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.auth.User;
import com.applegend.seokkeobom.auth.UserRepository;
import com.applegend.seokkeobom.result.ResultDtos.PresenceInfo;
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

/**
 * 결과물을 함께 보는 참여자 커서. 클라이언트가 /app/sessions/{sessionId}/presence 로 지금 보는 항목과 커서 위치를 보내면
 * 같은 세션 참여자 모두에게 PRESENCE 이벤트로 전달한다. 세션 참여자인지는 StompAuthInterceptor 가 이미 확인했다.
 */
@Controller
public class PresenceController {
    private static final Logger log = LoggerFactory.getLogger(PresenceController.class);

    private final PresenceRegistry registry;
    private final ResultRepository results;
    private final UserRepository users;
    private final SessionEventPublisher events;

    public PresenceController(PresenceRegistry registry, ResultRepository results, UserRepository users,
                              SessionEventPublisher events) {
        this.registry = registry;
        this.results = results;
        this.users = users;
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
        boolean belongs = results.findById(message.resultId())
                .filter(r -> !r.isDeleted() && r.getSessionId().equals(sessionId)).isPresent();
        if (!belongs) return;
        String name = users.findById(userId).map(User::getName).orElse("팀원");
        PresenceInfo info = registry.update(message.resultId(), userId, name, message.itemKey(), message.state(),
                message.cursor(), now);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", info.userId());
        data.put("name", info.name());
        data.put("resultId", info.resultId());
        data.put("itemKey", info.itemKey());
        data.put("state", info.state());
        data.put("cursor", info.cursor());
        data.put("expiresAt", info.expiresAt());
        events.publish(sessionId, SessionEventPublisher.PRESENCE, data);
    }
}
