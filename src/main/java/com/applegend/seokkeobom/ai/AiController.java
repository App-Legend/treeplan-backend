package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.common.ApiException;
import com.applegend.seokkeobom.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 키 연결 확인. 화면이 키를 저장하기 전에, 또는 '연결 확인' 버튼으로 부른다. */
@RestController
public class AiController {
    /** 키가 어디서 왔는지: 요청 헤더 / 서버 설정 / 키 없음(예시 모드) */
    public enum KeySource { REQUEST_KEY, SERVER_KEY, MOCK }

    /** aiEnabled: 실제 AI 로 동작하는지. mode·wordMode: 아이디어·단어에 쓰는 모델 표시. 키 값은 싣지 않는다 */
    public record KeyCheckResponse(boolean aiEnabled, KeySource source, String mode, String wordMode) {}

    private final AiClient ai;
    private final KeyCheckLimiter limiter;

    public AiController(AiClient ai, KeyCheckLimiter limiter) {
        this.ai = ai;
        this.limiter = limiter;
    }

    /** POST /ai/key-check — 헤더 X-Gemini-Key 가 있으면 그 키를, 없으면 서버 설정을 확인한다 */
    @PostMapping("/ai/key-check")
    public KeyCheckResponse keyCheck() {
        Long userId = CurrentUser.id();
        if (!limiter.tryAcquire(userId)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_KEY_CHECKS",
                    "키 확인을 너무 자주 했어요. 1분쯤 뒤 다시 시도해 주세요.");
        }
        try {
            ai.verifyKey();
        } catch (AiKeyException e) {
            throw ApiException.badRequest("INVALID_AI_KEY", e.getMessage());
        } catch (AiException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_KEY_CHECK_FAILED", e.getMessage());
        }
        String header = RoutingAiClient.currentRequestKey();
        String mode = ai.mode();
        KeySource source = header != null && !header.isBlank() ? KeySource.REQUEST_KEY
                : "mock".equals(mode) ? KeySource.MOCK : KeySource.SERVER_KEY;
        return new KeyCheckResponse(source != KeySource.MOCK, source, mode, ai.wordMode());
    }
}
