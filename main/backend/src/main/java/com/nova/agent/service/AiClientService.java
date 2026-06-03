package com.nova.agent.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nova.agent.model.ChatAttachment;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AiClientService {
    private static final int MAX_TOKENS = 2048;
    private static final int REQUEST_TIMEOUT_SECONDS = 35;

    private final EnvService envService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();

    public AiClientService(EnvService envService, ObjectMapper objectMapper) {
        this.envService = envService;
        this.objectMapper = objectMapper;
    }

    public String reply(List<Map<String, String>> messages, ProviderRegistry.AiProvider provider) {
        return reply(messages, provider, List.of());
    }

    public String reply(List<Map<String, String>> messages, ProviderRegistry.AiProvider provider, List<ChatAttachment> attachments) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ProviderRegistry.BASE_URL + "/chat/completions"))
                    .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
                    .header("Authorization", "Bearer " + apiKey(provider))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload(messages, provider, attachments))))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                return "Model API error " + response.statusCode() + ":\n" + response.body();
            }

            JsonNode message = objectMapper.readTree(response.body())
                    .path("choices")
                    .path(0)
                    .path("message");
            String content = message.path("content").asText("").trim();
            String reasoning = message.path("reasoning_content").asText("").trim();
            if (!reasoning.isEmpty() && !content.isEmpty()) {
                return "<think>\n" + reasoning + "\n</think>\n\n" + content;
            } else if (!reasoning.isEmpty()) {
                return reasoning;
            }
            return content;

        } catch (Exception error) {
            return "Model request error: " + error.getMessage();
        }
    }

    private Map<String, Object> payload(List<Map<String, String>> messages, ProviderRegistry.AiProvider provider, List<ChatAttachment> attachments) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", provider.model());
        payload.put("messages", messagesWithAttachments(messages, attachments));
        payload.put("temperature", provider.temperature());
        payload.put("top_p", provider.topP());
        payload.put("max_tokens", MAX_TOKENS);
        payload.put("stream", false);
        if (provider.extraBody() != null) {
            payload.putAll(provider.extraBody());
        }
        return payload;
    }

    private List<Map<String, Object>> messagesWithAttachments(List<Map<String, String>> messages, List<ChatAttachment> attachments) {
        List<Map<String, Object>> result = new ArrayList<>();
        boolean hasAttachments = attachments != null && !attachments.isEmpty();
        int lastUserIndex = -1;
        for (int index = 0; index < messages.size(); index++) {
            if ("user".equals(messages.get(index).get("role"))) {
                lastUserIndex = index;
            }
        }

        for (int index = 0; index < messages.size(); index++) {
            Map<String, String> message = messages.get(index);
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("role", message.get("role"));
            if (hasAttachments && index == lastUserIndex) {
                copy.put("content", multimodalContent(message.get("content"), attachments));
            } else {
                copy.put("content", message.get("content"));
            }
            result.add(copy);
        }
        return result;
    }

    private List<Map<String, Object>> multimodalContent(String text, List<ChatAttachment> attachments) {
        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of("type", "text", "text", text == null ? "" : text));
        for (ChatAttachment attachment : attachments) {
            if (attachment == null || attachment.dataUrl() == null || attachment.dataUrl().isBlank()) {
                continue;
            }
            content.add(Map.of(
                    "type", "image_url",
                    "image_url", Map.of("url", attachment.dataUrl())
            ));
        }
        return content;
    }


    private String apiKey(ProviderRegistry.AiProvider provider) {
        String key = envService.get(provider.apiKeyEnv());
        if (key.isBlank() && !provider.fallbackApiKeyEnv().isBlank()) {
            key = envService.get(provider.fallbackApiKeyEnv());
        }
        if (key.isBlank()) {
            throw new IllegalStateException("Set " + provider.apiKeyEnv() + " in .env.");
        }
        return key;
    }

    public static List<Map<String, String>> copyMessages(List<Map<String, String>> messages) {
        List<Map<String, String>> copy = new ArrayList<>();
        for (Map<String, String> message : messages) {
            copy.add(new LinkedHashMap<>(message));
        }
        return copy;
    }
}
