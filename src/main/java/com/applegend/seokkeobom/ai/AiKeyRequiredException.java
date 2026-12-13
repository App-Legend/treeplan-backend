package com.applegend.seokkeobom.ai;

/**
 * 이 기능은 실제 AI 가 필요한데 쓸 키가 없다 (요청에 Gemini 키도, 서버 GEMINI_API_KEY 도 없음).
 * 키가 틀린 것({@link AiKeyException})과 달리, 사용자에게 키를 연결하라고 안내한다.
 */
public class AiKeyRequiredException extends AiException {
    public AiKeyRequiredException(String message) { super(message); }
}
