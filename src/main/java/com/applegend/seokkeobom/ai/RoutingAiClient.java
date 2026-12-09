package com.applegend.seokkeobom.ai;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/** (뼈대) 요청마다 쓸 AI 클라이언트를 고른다. 아직 기본 클라이언트만 쓴다. */
public class RoutingAiClient implements AiClient {
    private final AiClient defaultClient;

    public RoutingAiClient(AiClient defaultClient, Function<String, AiClient> userKeyClients,
                           Supplier<String> requestKey) {
        this.defaultClient = defaultClient;
    }

    @Override
    public IdeaDraft generateIdea(GenerationContext ctx) {
        return defaultClient.generateIdea(ctx);
    }

    @Override
    public Map<String, String> generateResult(GenerationContext ctx) {
        return defaultClient.generateResult(ctx);
    }

    @Override
    public List<String> generateWords(WordContext ctx) {
        return defaultClient.generateWords(ctx);
    }

    @Override
    public String mode() {
        return defaultClient.mode();
    }

    @Override
    public String wordMode() {
        return defaultClient.wordMode();
    }
}
