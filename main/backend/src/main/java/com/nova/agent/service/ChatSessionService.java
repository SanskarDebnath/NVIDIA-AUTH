package com.nova.agent.service;

import com.nova.agent.model.ChatResponse;
import com.nova.agent.model.ChatAttachment;
import com.nova.agent.model.ToolEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.fasterxml.jackson.databind.ObjectMapper;



import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatSessionService {
    private static final int MAX_HISTORY_MESSAGES = 24;
    private static final int MAX_TOOL_ROUNDS = 6;

    private final ProviderRegistry providerRegistry;
    private final PromptService promptService;
    private final AiClientService aiClientService;
    private final ToolParser toolParser;
    private final ToolService toolService;
    private final ObjectMapper objectMapper;
    private final MultiAgentOrchestratorService multiAgentOrchestratorService;
    private final Map<String, List<Map<String, String>>> sessions = new ConcurrentHashMap<>();


    public ChatSessionService(
            ProviderRegistry providerRegistry,
            PromptService promptService,
            AiClientService aiClientService,
            ToolParser toolParser,
            ToolService toolService,
            ObjectMapper objectMapper,
            MultiAgentOrchestratorService multiAgentOrchestratorService
    ) {
        this.providerRegistry = providerRegistry;
        this.promptService = promptService;
        this.aiClientService = aiClientService;
        this.toolParser = toolParser;
        this.toolService = toolService;
        this.objectMapper = objectMapper;
        this.multiAgentOrchestratorService = multiAgentOrchestratorService;
    }


    public ChatResponse chat(String sessionId, String providerId, String message) {
        return chat(sessionId, providerId, message, List.of());
    }

    public ChatResponse chat(String sessionId, String providerId, String message, List<ChatAttachment> attachments) {
        if (ProviderRegistry.ORCHESTRATOR_ID.equals(providerId)) {
            return multiAgentOrchestratorService.chat(sessionId, providerId, message, attachments);
        }
        String id = sessionId == null || sessionId.isBlank() ? UUID.randomUUID().toString() : sessionId;
        List<Map<String, String>> history = sessions.computeIfAbsent(id, ignored -> newSession());
        ProviderRegistry.AiProvider provider = hasAttachments(attachments) ? providerRegistry.vision() : providerRegistry.get(providerId);
        List<ToolEvent> allEvents = new ArrayList<>();

        history.add(msg("user", message));
        trim(history);

        String assistantText = "";
        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            assistantText = aiClientService.reply(AiClientService.copyMessages(history), provider, round == 0 ? safeAttachments(attachments) : List.of());
            if (assistantText == null || assistantText.isBlank()) {
                assistantText = "No response text returned by the model.";
                break;
            }

            history.add(msg("assistant", assistantText));
            trim(history);

            List<ToolEvent> events = new ArrayList<>();
            events.addAll(toolService.saveFiles(toolParser.fileBlocks(assistantText)));
            events.addAll(toolService.runTools(toolParser.toolRequests(assistantText)));
            allEvents.addAll(events);

            if (events.isEmpty()) {
                break;
            }

            history.add(msg("user", "Tool results:\n\n" + formatEvents(events)));
            trim(history);
        }

        return new ChatResponse(id, assistantText, allEvents);
    }

    public void chatStream(String sessionId, String providerId, String message, SseEmitter emitter) {
        chatStream(sessionId, providerId, message, List.of(), emitter);
    }

    public void chatStream(String sessionId, String providerId, String message, List<ChatAttachment> attachments, SseEmitter emitter) {
        if (ProviderRegistry.ORCHESTRATOR_ID.equals(providerId)) {
            multiAgentOrchestratorService.chatStream(sessionId, providerId, message, attachments, emitter);
            return;
        }
        String id = sessionId == null || sessionId.isBlank() ? UUID.randomUUID().toString() : sessionId;
        List<Map<String, String>> history = sessions.computeIfAbsent(id, ignored -> newSession());
        ProviderRegistry.AiProvider provider = hasAttachments(attachments) ? providerRegistry.vision() : providerRegistry.get(providerId);

        history.add(msg("user", message));
        trim(history);

        try {
            for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
                String assistantText = aiClientService.reply(AiClientService.copyMessages(history), provider, round == 0 ? safeAttachments(attachments) : List.of());
                if (assistantText == null || assistantText.isBlank()) {
                    assistantText = "No response text returned by the model.";
                    sendEvent(emitter, Map.of("type", "text", "content", assistantText));
                    history.add(msg("assistant", assistantText));
                    trim(history);
                    break;
                }

                sendEvent(emitter, Map.of("type", "text", "content", assistantText));
                history.add(msg("assistant", assistantText));
                trim(history);

                List<ToolEvent> events = new ArrayList<>();
                events.addAll(toolService.saveFiles(toolParser.fileBlocks(assistantText)));
                events.addAll(toolService.runTools(toolParser.toolRequests(assistantText)));

                for (ToolEvent event : events) {
                    sendEvent(emitter, Map.of(
                        "type", "tool", 
                        "tool", event.tool(), 
                        "input", event.input(), 
                        "output", event.output()
                    ));
                }

                if (events.isEmpty()) {
                    break;
                }

                history.add(msg("user", "Tool results:\n\n" + formatEvents(events)));
                trim(history);
            }
            sendEvent(emitter, Map.of("type", "done", "sessionId", id));
            emitter.complete();
        } catch (Exception e) {
            sendEvent(emitter, Map.of("type", "error", "content", "Execution error: " + e.getMessage()));
            try {
                emitter.completeWithError(e);
            } catch (Exception ignored) {}
        }
    }

    private void sendEvent(SseEmitter emitter, Object data) {
        try {
            emitter.send(SseEmitter.event()
                .data(objectMapper.writeValueAsString(data))
                .id(UUID.randomUUID().toString())
            );
        } catch (Exception ignored) {
        }
    }


    private List<Map<String, String>> newSession() {
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(msg("system", promptService.systemPrompt()));
        return messages;
    }

    private Map<String, String> msg(String role, String content) {
        Map<String, String> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content == null ? "" : content);
        return message;
    }

    private String formatEvents(List<ToolEvent> events) {
        List<String> lines = new ArrayList<>();
        for (ToolEvent event : events) {
            lines.add("[tool:%s]\ninput: %s\n%s".formatted(event.tool(), event.input(), event.output()));
        }
        return String.join("\n\n", lines);
    }

    private boolean hasAttachments(List<ChatAttachment> attachments) {
        return attachments != null && !attachments.isEmpty();
    }

    private List<ChatAttachment> safeAttachments(List<ChatAttachment> attachments) {
        return attachments == null ? List.of() : attachments;
    }

    private void trim(List<Map<String, String>> messages) {
        if (messages.size() <= MAX_HISTORY_MESSAGES) {
            return;
        }
        Map<String, String> system = messages.get(0);
        List<Map<String, String>> tail = new ArrayList<>(messages.subList(messages.size() - MAX_HISTORY_MESSAGES + 1, messages.size()));
        messages.clear();
        messages.add(system);
        messages.addAll(tail);
    }
}
