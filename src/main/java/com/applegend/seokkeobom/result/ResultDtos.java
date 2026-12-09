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
                                 List<WordReason> wordReasons, List<String> improvementQuestions) {}

    public record UpdateRequest(Map<String, String> items) {}
    public record RegenerateRequest(String feedback) {}
    public record DeleteResponse(boolean success) {}
}
