package com.applegend.seokkeobom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.function.Function;

@Configuration
public class AiConfig {
    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    public AiClient aiClient(@Value("${app.ai.gemini-api-key}") String apiKey,
                             @Value("${app.ai.gemini-model}") String model,
                             @Value("${app.ai.gemini-word-model}") String wordModel,
                             @Value("${app.ai.gemini-fallback-model}") String fallbackModel,
                             @Value("${app.ai.gemini-base-url}") String baseUrl,
                             @Value("${app.ai.timeout-seconds}") long timeoutSeconds,
                             @Value("${app.ai.word-timeout-seconds}") long wordTimeoutSeconds,
                             @Value("${app.ai.fallback-timeout-seconds}") long fallbackTimeoutSeconds,
                             @Value("${app.ai.mock-words:false}") boolean mockWordsAllowed,
                             ObjectMapper objectMapper) {
        Function<String, AiClient> geminiWith = key -> new GeminiAiClient(baseUrl, key, model, wordModel, fallbackModel,
                Duration.ofSeconds(timeoutSeconds), Duration.ofSeconds(wordTimeoutSeconds),
                Duration.ofSeconds(fallbackTimeoutSeconds), objectMapper);
        AiClient serverDefault;
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY가 없어 예시(mock) 모드로 실행합니다. 실제 AI 결과가 아닙니다. "
                    + "요청 헤더 {}로 받은 키가 있으면 그 키로 Gemini 를 부릅니다.", RoutingAiClient.HEADER);
            serverDefault = new MockAiClient();
        } else {
            log.info("Gemini 모델 {} 사용 (단어 생성 {}, 대체 {})", model, wordModel, fallbackModel);
            serverDefault = geminiWith.apply(apiKey);
        }
        return new RoutingAiClient(serverDefault, geminiWith, RoutingAiClient::currentRequestKey, mockWordsAllowed);
    }
}
