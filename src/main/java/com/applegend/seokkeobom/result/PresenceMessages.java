package com.applegend.seokkeobom.result;

import java.util.Set;

/**
 * 참여자 상태 메시지(STOMP /app/sessions/{id}/presence)의 값 규칙.
 * 결과물 화면에서는 resultId(+항목·커서)를, 단어 트리에서는 resultId 없이 categoryId(+단어)를 보낸다.
 */
public final class PresenceMessages {
    private PresenceMessages() {}

    public static final String VIEWING = "VIEWING";
    public static final String EDITING = "EDITING";
    /** 더 이상 보거나 고치지 않음 (상태를 지운다) */
    public static final String IDLE = "IDLE";
    public static final Set<String> STATES = Set.of(VIEWING, EDITING, IDLE);

    /** 이벤트 data.scope: 결과물 화면의 커서 */
    public static final String SCOPE_RESULT = "RESULT";
    /** 이벤트 data.scope: 단어 트리에서 보고 있는 단어 */
    public static final String SCOPE_WORD = "WORD";

    public static final int MAX_ITEM_KEY_LENGTH = 40;
    /** 항목 본문은 5000자 이하이므로 커서 위치도 그 안이다 */
    public static final int MAX_CURSOR = 5000;

    public record Message(Long resultId, String itemKey, String state, Integer cursor, Long categoryId, Long wordId) {
        /** 결과물 화면용 메시지 */
        public Message(Long resultId, String itemKey, String state, Integer cursor) {
            this(resultId, itemKey, state, cursor, null, null);
        }

        /** 단어 트리용 메시지 (resultId 없이 분야와 단어) */
        public static Message word(Long categoryId, Long wordId, String state) {
            return new Message(null, null, state, null, categoryId, wordId);
        }

        /** resultId 가 없고 categoryId 가 있으면 단어 트리용이다 */
        public boolean isWord() {
            return resultId == null && categoryId != null;
        }
    }

    /** 이 메시지를 받아들일 수 있는 형태인지 (결과물·단어가 세션에 속하는지는 따로 확인한다) */
    public static boolean isValid(Message m) {
        if (m == null || m.state() == null || !STATES.contains(m.state())) return false;
        if (m.isWord()) return true;
        if (m.resultId() == null) return false;
        if (m.itemKey() != null && m.itemKey().length() > MAX_ITEM_KEY_LENGTH) return false;
        return m.cursor() == null || (m.cursor() >= 0 && m.cursor() <= MAX_CURSOR);
    }
}
