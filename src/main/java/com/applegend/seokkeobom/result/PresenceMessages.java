package com.applegend.seokkeobom.result;

import java.util.Set;

/** 참여자 상태 메시지(STOMP /app/sessions/{id}/presence)의 값 규칙 */
public final class PresenceMessages {
    private PresenceMessages() {}

    public static final String VIEWING = "VIEWING";
    public static final String EDITING = "EDITING";
    /** 더 이상 보거나 고치지 않음 (상태를 지운다) */
    public static final String IDLE = "IDLE";
    public static final Set<String> STATES = Set.of(VIEWING, EDITING, IDLE);

    public static final int MAX_ITEM_KEY_LENGTH = 40;
    /** 항목 본문은 5000자 이하이므로 커서 위치도 그 안이다 */
    public static final int MAX_CURSOR = 5000;

    public record Message(Long resultId, String itemKey, String state, Integer cursor) {}

    /** 이 메시지를 받아들일 수 있는 형태인지 (결과물이 세션에 속하는지는 따로 확인한다) */
    public static boolean isValid(Message m) {
        if (m == null || m.resultId() == null || m.state() == null || !STATES.contains(m.state())) return false;
        if (m.itemKey() != null && m.itemKey().length() > MAX_ITEM_KEY_LENGTH) return false;
        return m.cursor() == null || (m.cursor() >= 0 && m.cursor() <= MAX_CURSOR);
    }
}
