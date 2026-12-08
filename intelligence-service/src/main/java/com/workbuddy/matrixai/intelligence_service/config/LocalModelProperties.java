package com.workbuddy.matrixai.intelligence_service.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

// Settings for the self-hosted local models, served through the Ollama instance
// already running on agx_main (see k8s/stateful/ollama.yaml for the in-cluster
// Service that points at it). Replaces the earlier single-model Docker Model
// Runner setup (DMR had its own KV-cache-sizing OOM problems and 12+ crash
// restarts under load; Ollama manages its own model memory instead).
// Shared by AiConfig (builds the client), AiGenerationServiceImpl (routes to it,
// picking the specific model per request) and ChatController (lists all of them
// alongside the OpenRouter catalog).
//
// All models share one Ollama host/API, so there's a single OpenAiApi/baseUrl —
// the model id itself is sent per-request (see AiConfig#localChatClient and
// AiGenerationServiceImpl's modelOverride), not baked into the client.
//
// Deliberately excludes "qwen2.5-coder:7b", also pulled on that Ollama instance:
// verified by hand (curl .../v1/chat/completions with a "tools" payload) that it
// answers tool-call requests as plain-text JSON in `content` with
// finish_reason=stop, not a structured `tool_calls` array — the same failure
// mode the old DMR setup hit. Every model listed here was confirmed to return
// a proper `tool_calls` + finish_reason=tool_calls response instead, since
// CodeGenerationTools depends on that for every request.
@Data
@ConfigurationProperties(prefix = "ai.chat.local")
public class LocalModelProperties {
    private boolean enabled = true;
    private String baseUrl = "http://ollama.matrix-core.svc.cluster.local:11434";
    private String completionsPath = "/v1/chat/completions";
    private String apiKey = "ollama";
    private List<LocalModel> models = List.of(
            new LocalModel("qwen3:8b", "Qwen3 8B (Local)", 40960),
            new LocalModel("qwen3:14b", "Qwen3 14B (Local)", 40960),
            new LocalModel("qwen3:32b-q4_K_M", "Qwen3 32B (Local)", 40960)
    );

    public boolean isLocalModel(String modelId) {
        return modelId != null && models.stream().anyMatch(m -> m.getModelId().equals(modelId));
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LocalModel {
        private String modelId;
        private String displayName;
        private Integer contextLength;
    }
}
