package com.nova.agent.service;

import com.nova.agent.model.ProviderInfo;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class ProviderRegistry {
    public static final String BASE_URL = "https://integrate.api.nvidia.com/v1";
    public static final String ORCHESTRATOR_ID = "orchestrator";

    private final Map<String, AiProvider> providers = Map.of(
            "gptoss20", new AiProvider(
                    "gptoss20",
                    "GPT-OSS 20B",
                    "openai/gpt-oss-20b",
                    "NVIDIA_API_KEY",
                    "",
                    false,
                    0.3,
                    1.0,
                    Map.of("max_tokens", 4096)
            ),
            "deepseek", new AiProvider(
                    "deepseek",
                    "DeepSeek",
                    "deepseek-ai/deepseek-v4-pro",
                    "NVIDIA_API_KEY",
                    "",
                    true,
                    0.7,
                    0.9,
                    Map.of("chat_template_kwargs", Map.of("thinking", false))
            ),
            "openai", new AiProvider(
                    "openai",
                    "OpenAI",
                    "openai/gpt-oss-120b",
                    "OPENAI_NVIDIA_API_KEY",
                    "NVIDIA_API_KEY",
                    false,
                    1.0,
                    1.0,
                    Map.of()
            ),
            "kimi", new AiProvider(
                    "kimi",
                    "Kimi K2.6",
                    "moonshotai/kimi-k2.6",
                    "KIMI_NVIDIA_API_KEY",
                    "",
                    false,
                    1.0,
                    1.0,
                    Map.of("max_tokens", 16384)
            ),
            "qwen", new AiProvider(
                    "qwen",
                    "Qwen 3.5",
                    "qwen/qwen3.5-397b-a17b",
                    "QWEN_NVIDIA_API_KEY",
                    "",
                    false,
                    0.6,
                    0.95,
                    Map.of(
                            "max_tokens", 16384,
                            "top_k", 20,
                            "presence_penalty", 0,
                            "repetition_penalty", 1
                    )
            ),
            "qwenvl", new AiProvider(
                    "qwenvl",
                    "Qwen VL",
                    "qwen/qwen2.5-vl-72b-instruct",
                    "QWEN_NVIDIA_API_KEY",
                    "",
                    false,
                    0.2,
                    0.95,
                    Map.of("max_tokens", 4096)
            ),
            "nemotron", new AiProvider(
                    "nemotron",
                    "NVIDIA Nemotron",
                    "nvidia/nemotron-3-super-120b-a12b",
                    "NVIDIA_API_KEY",
                    "",
                    true,
                    1.0,
                    0.95,
                    Map.of(
                            "max_tokens", 16384,
                            "reasoning_budget", 16384,
                            "chat_template_kwargs", Map.of("enable_thinking", true)
                    )
            )
    );


    public AiProvider get(String id) {
        return providers.getOrDefault(id == null ? "" : id, providers.get("deepseek"));
    }

    public List<ProviderInfo> list() {
        List<ProviderInfo> modelProviders = providers.values().stream()
                .map(provider -> new ProviderInfo(provider.id(), provider.label(), provider.model()))
                .toList();
        java.util.ArrayList<ProviderInfo> result = new java.util.ArrayList<>();
        result.add(new ProviderInfo(ORCHESTRATOR_ID, "Autonomous Multi-Agent", "refine -> route -> plan -> code -> review"));
        result.addAll(modelProviders);
        return result;
    }

    public AiProvider promptRefiner() {
        return get("gptoss20");
    }

    public AiProvider router() {
        return get("gptoss20");
    }

    public AiProvider planner() {
        return get("kimi");
    }

    public AiProvider coder(String requestedProviderId) {
        if (requestedProviderId == null || requestedProviderId.isBlank() || ORCHESTRATOR_ID.equals(requestedProviderId)) {
            return get("deepseek");
        }
        return get(requestedProviderId);
    }

    public AiProvider reviewer() {
        return get("openai");
    }

    public AiProvider vision() {
        return get("qwenvl");
    }

    public record AiProvider(
            String id,
            String label,
            String model,
            String apiKeyEnv,
            String fallbackApiKeyEnv,
            boolean stream,
            double temperature,
            double topP,
            Map<String, Object> extraBody
    ) {
    }
}
