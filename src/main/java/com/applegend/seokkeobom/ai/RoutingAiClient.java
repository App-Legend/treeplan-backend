package com.applegend.seokkeobom.ai;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * 요청마다 쓸 AI 클라이언트를 고른다.
 * 요청 헤더 {@value #HEADER} 로 Gemini 키가 오면 그 키로 만든 클라이언트를, 없으면 서버 기본 클라이언트
 * (서버 GEMINI_API_KEY 가 있으면 Gemini, 없으면 예시 모드)를 쓴다.
 * 사용자 키는 그 요청에서만 쓰고 저장하거나 기억하지 않으며, 로그와 오류 메시지에도 넣지 않는다.
 */
public class RoutingAiClient implements AiClient {
    public static final String HEADER = "X-Gemini-Key";
    /** Gemini 키에 쓰이는 문자(영문·숫자·_ - .)만 허용한다. 길이 제한은 엉뚱한 값을 Gemini 로 보내지 않기 위한 것. */
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Za-z0-9_.\\-]{20,256}");

    private final AiClient defaultClient;
    private final Function<String, AiClient> userKeyClients;
    private final Supplier<String> requestKey;

    public RoutingAiClient(AiClient defaultClient, Function<String, AiClient> userKeyClients,
                           Supplier<String> requestKey) {
        this.defaultClient = defaultClient;
        this.userKeyClients = userKeyClients;
        this.requestKey = requestKey;
    }

    /** 지금 처리 중인 HTTP 요청의 X-Gemini-Key 헤더 (요청 밖이면 null) */
    public static String currentRequestKey() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getHeader(HEADER);
        }
        return null;
    }

    @Override
    public IdeaDraft generateIdea(GenerationContext ctx) {
        return call(client -> client.generateIdea(ctx));
    }

    @Override
    public Map<String, String> generateResult(GenerationContext ctx) {
        return call(client -> client.generateResult(ctx));
    }

    @Override
    public List<String> generateWords(WordContext ctx) {
        return call(client -> client.generateWords(ctx));
    }

    /** 요청 헤더에 키가 있으면 그 키를, 없으면 서버 기본 클라이언트(서버 키 또는 예시 모드)를 확인한다. */
    @Override
    public void verifyKey() {
        resolve().verifyKey();
    }

    /** 응답에 싣는 표시 값이라 형식이 틀린 키여도 오류를 내지 않고 서버 기본값을 돌려준다. */
    @Override
    public String mode() {
        return modeClient().mode();
    }

    @Override
    public String wordMode() {
        return modeClient().wordMode();
    }

    private AiClient modeClient() {
        try {
            return resolve();
        } catch (AiKeyException e) {
            return defaultClient;
        }
    }

    private <T> T call(Function<AiClient, T> action) {
        AiClient client = resolve();
        try {
            return action.apply(client);
        } catch (AiKeyException e) {
            if (client != defaultClient) throw e;
            // 서버에 설정된 키의 문제다. 사용자에게 키를 다시 확인하라고 하면 안 된다.
            throw new AiException("AI 서비스 설정에 문제가 있어요. 관리자에게 알려 주세요.", e);
        }
    }

    private AiClient resolve() {
        String raw = requestKey.get();
        if (raw == null || raw.isBlank()) return defaultClient;
        String key = raw.strip();
        if (!KEY_FORMAT.matcher(key).matches()) {
            throw new AiKeyException("입력한 Gemini 키 형식이 올바르지 않아요. 키를 다시 확인해 주세요.");
        }
        return userKeyClients.apply(key);
    }
}
