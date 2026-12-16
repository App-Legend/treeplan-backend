package com.applegend.seokkeobom.result;

import com.applegend.seokkeobom.common.GenerationStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ResultDtos {
    private ResultDtos() {}

    public record ResultItem(String key, String label, String description, String content) {}

    /** 사용한 단어 하나가 아이디어에서 맡은 역할과 연결 이유 */
    public record WordReason(String word, String reason) {}

    public record ResultResponse(Long resultId, Long ideaId, Long sessionId, String title, String ideaSummary,
                                 Long categoryId, String categoryName, List<String> words, List<ResultItem> items,
                                 GenerationStatus status, String failureReason, boolean edited,
                                 Instant createdAt, Instant updatedAt, String authorName, boolean canDelete,
                                 String notice, String aiMode,
                                 /* false면 게스트가 만든 결과 → 화면은 loginPrompt로 로그인 권유 팝업을 띄운다 */
                                 boolean saved, String loginPrompt,
                                 /* 단어별 연결 이유와 개선 질문. 이전에 만든 결과물은 빈 목록 */
                                 List<WordReason> wordReasons, List<String> improvementQuestions,
                                 /* 항목별 수정 횟수. 수정할 때 baseVersions 로 돌려보내면 그 사이 다른 사람이 고친 항목을 덮어쓰지 않는다 */
                                 Map<String, Integer> itemVersions) {}

    /** baseVersions 는 선택이다. 보내지 않으면 예전처럼 마지막 저장이 이긴다. */
    public record UpdateRequest(Map<String, String> items, Map<String, Integer> baseVersions) {}

    /** 누가 어떤 항목을 보거나 고치는 중인지 (참여자 커서 표시용) */
    public record PresenceInfo(Long userId, String name, Long resultId, String itemKey, String state, Integer cursor,
                               String expiresAt) {}
    /** 단어 트리에서 팀원이 보고 있는 분야·단어 (wordId 가 없으면 트리만 보는 중) */
    public record WordPresenceInfo(Long userId, String name, Long categoryId, Long wordId, String word, String state,
                                   String expiresAt) {}
    public record RegenerateRequest(String feedback) {}
    public record DeleteResponse(boolean success) {}
}
