package com.applegend.seokkeobom.session;

import com.applegend.seokkeobom.auth.User;
import com.applegend.seokkeobom.auth.UserRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.AbstractSubProtocolEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

import java.security.Principal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 실시간 채널에 붙고 끊기는 것을 보고 참여자의 온라인·오프라인을 팀원에게 알린다.
 * 세션 알림(/topic/sessions/{id}/events)을 구독하면 온라인, 마지막 구독이 끊기고 {@code app.realtime.offline-grace}
 * 동안 다시 붙지 않으면 오프라인이다 (새로고침 때 깜빡이지 않게). 구독 권한 검사는 StompAuthInterceptor 가 먼저 한다.
 */
@Component
public class OnlineStatusListener {
    private static final Logger log = LoggerFactory.getLogger(OnlineStatusListener.class);
    private static final Pattern SESSION_TOPIC = Pattern.compile("^/topic/sessions/(\\d+)/events$");

    private final OnlineRegistry registry;
    private final SessionEventPublisher events;
    private final UserRepository users;
    private final Duration grace;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "online-status");
        t.setDaemon(true);
        return t;
    });

    public OnlineStatusListener(OnlineRegistry registry, SessionEventPublisher events, UserRepository users,
                                @Value("${app.realtime.offline-grace:PT5S}") Duration grace) {
        this.registry = registry;
        this.events = events;
        this.users = users;
        this.grace = grace;
    }

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor h = StompHeaderAccessor.wrap(event.getMessage());
        Matcher m = h.getDestination() == null ? null : SESSION_TOPIC.matcher(h.getDestination());
        Long userId = userId(event);
        if (m == null || !m.matches() || userId == null || h.getSessionId() == null) return;
        Long sessionId = Long.valueOf(m.group(1));
        if (registry.subscribed(sessionId, userId, h.getSessionId(), h.getSubscriptionId())) {
            publish(sessionId, userId, SessionEventPublisher.MEMBER_ONLINE);
        }
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        StompHeaderAccessor h = StompHeaderAccessor.wrap(event.getMessage());
        if (h.getSessionId() == null) return;
        scheduleOffline(registry.unsubscribed(h.getSessionId(), h.getSubscriptionId()));
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        scheduleOffline(registry.disconnected(event.getSessionId()));
    }

    private void scheduleOffline(List<OnlineRegistry.Member> dropped) {
        for (OnlineRegistry.Member d : dropped) {
            timer.schedule(() -> {
                try {
                    if (registry.confirmOffline(d.sessionId(), d.userId())) {
                        publish(d.sessionId(), d.userId(), SessionEventPublisher.MEMBER_OFFLINE);
                    }
                } catch (RuntimeException e) {
                    log.warn("Failed to publish offline status for session {}", d.sessionId(), e);
                }
            }, grace.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void publish(Long sessionId, Long userId, String type) {
        String name = users.findById(userId).map(User::getName).orElse("팀원");
        events.publish(sessionId, type, Map.of("userId", userId, "name", name));
    }

    private static Long userId(AbstractSubProtocolEvent event) {
        Principal user = event.getUser();
        if (user == null) return null;
        try {
            return Long.valueOf(user.getName());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @PreDestroy
    void stop() {
        timer.shutdownNow();
    }
}
