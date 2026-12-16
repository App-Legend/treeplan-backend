package com.applegend.seokkeobom.session;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/** 실시간 채널(화살표 ⑨): 서버가 세션 참여자에게 먼저 보내는 알림 */
@Component
public class SessionEventPublisher {
    public static final String MEMBER_JOINED = "MEMBER_JOINED";
    public static final String MEMBER_LEFT = "MEMBER_LEFT";
    /** 참여자가 실시간 채널에 붙음 (탭을 열고 세션 화면에 들어옴) */
    public static final String MEMBER_ONLINE = "MEMBER_ONLINE";
    /** 참여자의 마지막 연결이 끊기고 잠시 기다려도 다시 붙지 않음 (탭을 닫음 등) */
    public static final String MEMBER_OFFLINE = "MEMBER_OFFLINE";
    public static final String RESULT_CREATED = "RESULT_CREATED";
    public static final String SESSION_CLOSED = "SESSION_CLOSED";
    /** 팀원이 단어 트리에 가지를 뻗음 (협업) */
    public static final String TREE_EXPANDED = "TREE_EXPANDED";
    /** 누군가 단어 트리를 초기화함 */
    public static final String TREE_RESET = "TREE_RESET";
    /** 누군가 단어를 고정하거나 해제함. data.pinned 는 바뀐 뒤의 팀 공용 고정 목록 전체 */
    public static final String WORDS_PINNED = "WORDS_PINNED";
    /** 팀원이 결과물의 항목을 고침 (동시 편집) */
    public static final String RESULT_UPDATED = "RESULT_UPDATED";
    /** 팀원이 결과물의 어느 항목을 보거나 고치는 중인지 (참여자 커서) */
    public static final String PRESENCE = "PRESENCE";

    private final SimpMessagingTemplate messaging;

    public SessionEventPublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public record SessionEvent(String type, Long sessionId, String at, Map<String, Object> data) {}

    public static String destination(Long sessionId) {
        return "/topic/sessions/" + sessionId + "/events";
    }

    public void publish(Long sessionId, String type, Map<String, Object> data) {
        messaging.convertAndSend(destination(sessionId), new SessionEvent(type, sessionId, Instant.now().toString(), data));
    }
}
