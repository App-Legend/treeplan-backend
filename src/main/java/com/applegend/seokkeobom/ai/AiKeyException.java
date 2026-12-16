package com.applegend.seokkeobom.ai;

/**
 * 사용자가 보낸 Gemini 키 자체가 문제일 때의 AI 실패(형식 오류, Gemini 가 키를 거절).
 * 잠시 뒤 다시 시도하면 되는 일시 장애와 구분해서, 화면이 키 입력창을 다시 열 수 있게 한다.
 * message 에는 키 값을 절대 넣지 않는다.
 */
public class AiKeyException extends AiException {
    public AiKeyException(String message) { super(message); }
    public AiKeyException(String message, Throwable cause) { super(message, cause); }
}
