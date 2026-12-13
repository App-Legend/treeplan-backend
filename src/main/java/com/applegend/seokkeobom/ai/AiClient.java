package com.applegend.seokkeobom.ai;

import java.util.List;
import java.util.Map;

public interface AiClient {
    /** generateResult 가 돌려주는 맵에서 양식 항목이 아닌 덧붙임: 단어별 연결 이유는 'wordReason.0'~'wordReason.2'(입력 단어 순서) */
    String WORD_REASON_PREFIX = "wordReason.";
    /** 개선 질문은 줄바꿈으로 이어 붙인 문자열 */
    String QUESTIONS_KEY = "improvementQuestions";

    /** (가) 단어 3개 + 카테고리 → 아이디어 제목과 2~3문장 요약 */
    IdeaDraft generateIdea(GenerationContext ctx);

    /** (나) 아이디어 + 카테고리 양식 → 양식 항목 key별 본문 */
    Map<String, String> generateResult(GenerationContext ctx);

    /** (다) 하위 카테고리·상위 단어 → 관련 단어 목록 (단어 트리 가지 뻗기) */
    List<String> generateWords(WordContext ctx);

    String mode();

    /**
     * 키가 실제로 쓸 수 있는지 확인한다. 쓸 수 없으면 AiKeyException, 확인하지 못했으면 AiException.
     * 예시 모드는 확인할 것이 없으므로 아무 일도 하지 않는다.
     */
    default void verifyKey() {
    }

    /** 단어 생성에 쓰는 모델 표시 (따로 두지 않으면 mode()와 같음) */
    default String wordMode() {
        return mode();
    }
}
