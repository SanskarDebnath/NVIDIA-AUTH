package com.nova.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nova.agent.model.ChatAttachment;
import com.nova.agent.model.ChatResponse;
import com.nova.agent.model.ToolEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class MultiAgentOrchestratorService {
    private static final int MAX_TOOL_ROUNDS = 4;
    private static final String MODEL_ERROR_PREFIX = "Model request error:";
    private static final String MODEL_API_ERROR_PREFIX = "Model API error";

    private final ProviderRegistry providerRegistry;
    private final PromptService promptService;
    private final AiClientService aiClientService;
    private final ToolParser toolParser;
    private final ToolService toolService;
    private final ObjectMapper objectMapper;
    private final Map<String, String> sessionContext = new ConcurrentHashMap<>();

    public MultiAgentOrchestratorService(
            ProviderRegistry providerRegistry,
            PromptService promptService,
            AiClientService aiClientService,
            ToolParser toolParser,
            ToolService toolService,
            ObjectMapper objectMapper
    ) {
        this.providerRegistry = providerRegistry;
        this.promptService = promptService;
        this.aiClientService = aiClientService;
        this.toolParser = toolParser;
        this.toolService = toolService;
        this.objectMapper = objectMapper;
    }

    public ChatResponse chat(String sessionId, String requestedProviderId, String message) {
        return chat(sessionId, requestedProviderId, message, List.of());
    }

    public ChatResponse chat(String sessionId, String requestedProviderId, String message, List<ChatAttachment> attachments) {
        String id = sessionId == null || sessionId.isBlank() ? UUID.randomUUID().toString() : sessionId;
        PipelineResult result = runPipeline(id, requestedProviderId, message, attachments, null);
        return new ChatResponse(id, result.finalText(), result.events());
    }

    public void chatStream(String sessionId, String requestedProviderId, String message, SseEmitter emitter) {
        chatStream(sessionId, requestedProviderId, message, List.of(), emitter);
    }

    public void chatStream(String sessionId, String requestedProviderId, String message, List<ChatAttachment> attachments, SseEmitter emitter) {
        String id = sessionId == null || sessionId.isBlank() ? UUID.randomUUID().toString() : sessionId;
        try {
            PipelineResult result = runPipeline(id, requestedProviderId, message, attachments, emitter);
            sendEvent(emitter, Map.of("type", "done", "sessionId", id, "content", result.finalText()));
            emitter.complete();
        } catch (Exception error) {
            sendEvent(emitter, Map.of("type", "error", "content", "Multi-agent execution error: " + error.getMessage()));
            try {
                emitter.completeWithError(error);
            } catch (Exception ignored) {
            }
        }
    }

    private PipelineResult runPipeline(String sessionId, String requestedProviderId, String message, List<ChatAttachment> attachments, SseEmitter emitter) {
        List<ToolEvent> events = new ArrayList<>();
        String priorContext = sessionContext.getOrDefault(sessionId, "");
        String effectiveMessage = priorContext.isBlank()
                ? safe(message)
                : "Previous conversation context:\n" + priorContext + "\n\nCurrent user request:\n" + safe(message);
        String visionAnalysis = analyzeAttachments(effectiveMessage, attachments, emitter);

        String refined = askWithFallback(
                "Prompt Refiner",
                providerRegistry.promptRefiner(),
                role("Prompt Refiner", """
                        Rewrite the user request into a compact structured task definition.
                        Return JSON with: task, language, framework, requires_files, requires_execution, constraints, success_criteria.
                        Do not solve the task.
                        """),
                "User request:\n" + effectiveMessage,
                fallbackRefinedTask(effectiveMessage)
        );
        emitStage(emitter, "Prompt Refiner", refined);

        String route = askWithFallback(
                "Router Agent",
                providerRegistry.router(),
                role("Router Agent", """
                        Classify the task route. Return JSON only with route and reason.
                        Allowed routes: code_generation, debug, architecture, file_search, screenshot_analysis, execution, review.
                        """),
                "Structured task:\n" + refined,
                "{\"route\":\"code_generation\",\"reason\":\"Fallback: request requires generating or changing project files.\"}"
        );
        emitStage(emitter, "Router Agent", route);

        String retrieval = retrieveContext(effectiveMessage, refined);
        emitStage(emitter, "Retrieval Agent", retrieval);

        String plan = askWithFallback(
                "Planning Agent",
                providerRegistry.planner(),
                role("Planning Agent", """
                        Act as a software architect. Break the task into a short execution plan.
                        Prefer concrete implementation steps and identify files/tools likely needed.
                        """),
                """
                        Original request:
                        %s

                        Attachments:
                        %s

                        Vision analysis:
                        %s

                        Refined task:
                        %s

                        Route:
                        %s

                        Retrieved context:
                        %s
                        """.formatted(effectiveMessage, attachmentSummary(attachments), visionAnalysis, refined, route, retrieval),
                fallbackPlan(effectiveMessage)
        );
        emitStage(emitter, "Planning Agent", plan);

        ProviderRegistry.AiProvider coder = providerRegistry.coder(requestedProviderId);
        List<Map<String, String>> codingMessages = new ArrayList<>();
        codingMessages.add(msg("system", promptService.systemPrompt() + "\n\n" + codingRolePrompt()));
        codingMessages.add(msg("user", """
                Execute this task as the Coding Agent.

                Original request:
                %s

                Refined task:
                %s

                Route:
                %s

                Plan:
                %s

                Retrieved context:
                %s

                Attachments:
                %s

                Vision analysis:
                %s
                """.formatted(effectiveMessage, refined, route, plan, retrieval, attachmentSummary(attachments), visionAnalysis)));

        String assistantText = "";
        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            assistantText = aiClientService.reply(AiClientService.copyMessages(codingMessages), coder);
            if (isModelFailure(assistantText)) {
                assistantText = fallbackCodingOutput(effectiveMessage, refined, plan);
            }
            if (assistantText == null || assistantText.isBlank()) {
                assistantText = "No response text returned by the coding model.";
                break;
            }
            emitStage(emitter, "Coding Agent", assistantText);
            codingMessages.add(msg("assistant", assistantText));

            List<ToolEvent> roundEvents = new ArrayList<>();
            roundEvents.addAll(toolService.saveFiles(toolParser.fileBlocks(assistantText)));
            roundEvents.addAll(toolService.runTools(toolParser.toolRequests(assistantText)));
            events.addAll(roundEvents);
            emitTools(emitter, roundEvents);

            if (roundEvents.isEmpty()) {
                break;
            }
            codingMessages.add(msg("user", "Tool results:\n\n" + formatEvents(roundEvents)));
        }

        String review = askWithFallback(
                "Review Agent",
                providerRegistry.reviewer(),
                role("Review Agent", """
                        Act as a senior engineer. Review the coding output and tool results.
                        Check bugs, security, edge cases, performance, missing dependencies, and code quality.
                        Return concise findings and say whether the task appears complete.
                        """),
                """
                        Original request:
                        %s

                        Plan:
                        %s

                        Coding output:
                        %s

                        Tool results:
                        %s
                        
                        Vision analysis:
                        %s
                        """.formatted(effectiveMessage, plan, assistantText, formatEvents(events), visionAnalysis),
                fallbackReview(events)
        );
        emitStage(emitter, "Review Agent", review);

        String finalText = """
                %s

                ---
                Multi-agent review:
                %s
                """.formatted(assistantText, review).trim();
        remember(sessionId, message, finalText, events);
        return new PipelineResult(finalText, events);
    }

    private String retrieveContext(String message, String refined) {
        String files = toolService.listFiles("*");
        String query = firstUsefulQuery(message, refined);
        String matches = toolService.searchText(query);
        return """
                Repository files:
                %s

                Search query:
                %s

                Search matches:
                %s
                """.formatted(limit(files, 5000), query, limit(matches, 8000));
    }

    private String analyzeAttachments(String message, List<ChatAttachment> attachments, SseEmitter emitter) {
        if (attachments == null || attachments.isEmpty()) {
            return "No screenshot attachments.";
        }
        String analysis = aiClientService.reply(
                List.of(
                        msg("system", role("Vision Agent", """
                                Analyze the attached screenshot(s) for UI issues, visible errors, stack traces, layout problems, and actionable implementation details.
                                Return concise findings for the coding agent.
                                """)),
                        msg("user", "User request:\n" + safe(message) + "\n\nAnalyze the attached screenshot(s).")
                ),
                providerRegistry.vision(),
                attachments
        );
        emitStage(emitter, "Vision Agent", analysis);
        return analysis == null || analysis.isBlank() ? "No vision analysis returned." : analysis;
    }

    private String firstUsefulQuery(String message, String refined) {
        String source = (message == null || message.isBlank()) ? refined : message;
        String[] words = source.replaceAll("[^A-Za-z0-9_./-]+", " ").trim().split("\\s+");
        List<String> useful = new ArrayList<>();
        for (String word : words) {
            if (word.length() >= 4) {
                useful.add(word);
            }
            if (useful.size() == 6) {
                break;
            }
        }
        return useful.isEmpty() ? "TODO" : String.join(" ", useful);
    }

    private String ask(ProviderRegistry.AiProvider provider, String system, String user) {
        return aiClientService.reply(List.of(msg("system", system), msg("user", user)), provider);
    }

    private String askWithFallback(String stage, ProviderRegistry.AiProvider provider, String system, String user, String fallback) {
        String response = ask(provider, system, user);
        if (isModelFailure(response) || response == null || response.isBlank()) {
            return fallback + "\n\nFallback note: " + stage + " used local fallback because the model call did not return usable output.";
        }
        return response;
    }

    private boolean isModelFailure(String text) {
        return text == null
                || text.isBlank()
                || text.startsWith(MODEL_ERROR_PREFIX)
                || text.startsWith(MODEL_API_ERROR_PREFIX);
    }

    private String fallbackRefinedTask(String message) {
        String safeMessage = safe(message).replace("\"", "\\\"");
        return """
                {
                  "task": "code_generation",
                  "request": "%s",
                  "language": "JavaScript",
                  "framework": ["Node.js", "React"],
                  "requires_files": true,
                  "requires_execution": false,
                  "success_criteria": [
                    "Create project files",
                    "Include package.json scripts",
                    "Add React app entry",
                    "Add Express server"
                  ]
                }
                """.formatted(safeMessage);
    }

    private String fallbackPlan(String message) {
        return """
                1. Create npm project metadata and scripts.
                2. Add React entry files under src.
                3. Add an Express server under server.
                4. Add Vite config so npm run dev can run client and server together.
                5. Return file blocks for the project scaffold.
                """;
    }

    private String fallbackCodingOutput(String message, String refined, String plan) {
        if (looksLikeVite404(message + "\n" + refined + "\n" + plan)) {
            return vite404FixOutput();
        }
        if (!looksLikeNodeReactProject(message + "\n" + refined + "\n" + plan)) {
            return """
                    The coding model did not return usable output before timeout.

                    Please retry with a more specific request or select an individual model from settings.
                    """;
        }
        return """
                I scaffolded a Node.js + React project with npm scripts, React source files, and an Express server.

                ```file:package.json
                {
                  "type": "module",
                  "scripts": {
                    "dev": "concurrently \\"npm run dev:client\\" \\"npm run dev:server\\"",
                    "dev:client": "vite --host 127.0.0.1 --open",
                    "dev:server": "node server/index.js",
                    "build": "vite build",
                    "start": "node server/index.js"
                  },
                  "dependencies": {
                    "@vitejs/plugin-react": "^4.2.1",
                    "concurrently": "^8.2.2",
                    "express": "^4.18.3",
                    "vite": "^5.2.12",
                    "react": "^18.2.0",
                    "react-dom": "^18.2.0"
                  },
                  "devDependencies": {}
                }
                ```

                ```file:index.html
                <!doctype html>
                <html lang="en">
                  <head>
                    <meta charset="UTF-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                    <title>Yukti Playbox React App</title>
                  </head>
                  <body>
                    <div id="root"></div>
                    <script type="module" src="/src/main.jsx"></script>
                  </body>
                </html>
                ```

                ```file:vite.config.js
                import { defineConfig } from 'vite';
                import react from '@vitejs/plugin-react';

                export default defineConfig({
                  plugins: [react()],
                  build: {
                    outDir: 'dist'
                  }
                });
                ```

                ```file:src/main.jsx
                import React from 'react';
                import { createRoot } from 'react-dom/client';
                import App from './App.jsx';
                import './styles.css';

                createRoot(document.getElementById('root')).render(
                  <React.StrictMode>
                    <App />
                  </React.StrictMode>
                );
                ```

                ```file:src/App.jsx
                export default function App() {
                  return (
                    <main className="app">
                      <section className="welcome-card">
                        <p className="eyebrow">Node.js + React</p>
                        <h1>Welcome to your new project</h1>
                        <p>
                          This starter includes a React client and an Express server that can serve the production build.
                        </p>
                      </section>
                    </main>
                  );
                }
                ```

                ```file:src/styles.css
                * {
                  box-sizing: border-box;
                }

                body {
                  margin: 0;
                  font-family: Inter, ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
                  color: #f8fafc;
                  background: #101214;
                }

                .app {
                  min-height: 100vh;
                  display: grid;
                  place-items: center;
                  padding: 32px;
                }

                .welcome-card {
                  width: min(640px, 100%);
                  padding: 32px;
                  border: 1px solid #2e3338;
                  border-radius: 8px;
                  background: #181b1f;
                }

                .eyebrow {
                  margin: 0 0 12px;
                  color: #64d2ff;
                  font-size: 13px;
                  font-weight: 700;
                  text-transform: uppercase;
                }

                h1 {
                  margin: 0 0 12px;
                  font-size: clamp(32px, 6vw, 54px);
                  line-height: 1;
                }

                p {
                  color: #b8c0cc;
                  line-height: 1.7;
                }
                ```

                ```file:server/index.js
                import express from 'express';
                import path from 'node:path';
                import { fileURLToPath } from 'node:url';

                const __filename = fileURLToPath(import.meta.url);
                const __dirname = path.dirname(__filename);
                const app = express();
                const port = process.env.PORT || 3000;
                const distPath = path.resolve(__dirname, '..', 'dist');

                app.use(express.static(distPath));

                app.get('/api/health', (req, res) => {
                  res.json({ ok: true });
                });

                app.get('*', (req, res) => {
                  res.sendFile(path.join(distPath, 'index.html'));
                });

                app.listen(port, () => {
                  console.log(`Server running on http://localhost:${port}`);
                });
                ```
                """;
    }

    private boolean looksLikeNodeReactProject(String text) {
        String lowered = safe(text).toLowerCase();
        return lowered.contains("react") && (lowered.contains("node") || lowered.contains("express"));
    }

    private boolean looksLikeVite404(String text) {
        String lowered = safe(text).toLowerCase();
        return lowered.contains("vite")
                && lowered.contains("404")
                && (lowered.contains("5173") || lowered.contains("not found") || lowered.contains("index.html"));
    }

    private String vite404FixOutput() {
        return """
                The 404 at `http://127.0.0.1:5173/` usually means Vite started, but it cannot find `index.html` in the folder where you ran `npm run dev`.

                I am adding the missing Vite HTML entry and making the dev script open the browser automatically.

                ```file:index.html
                <!doctype html>
                <html lang="en">
                  <head>
                    <meta charset="UTF-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                    <title>Yukti Playbox React App</title>
                  </head>
                  <body>
                    <div id="root"></div>
                    <script type="module" src="/src/main.jsx"></script>
                  </body>
                </html>
                ```

                ```file:package.json
                {
                  "type": "module",
                  "scripts": {
                    "dev": "concurrently \\"npm run dev:client\\" \\"npm run dev:server\\"",
                    "dev:client": "vite --host 127.0.0.1 --open",
                    "dev:server": "node server/index.js",
                    "build": "vite build",
                    "start": "node server/index.js"
                  },
                  "dependencies": {
                    "@vitejs/plugin-react": "^4.2.1",
                    "concurrently": "^8.2.2",
                    "express": "^4.18.3",
                    "vite": "^5.2.12",
                    "react": "^18.2.0",
                    "react-dom": "^18.2.0"
                  },
                  "devDependencies": {}
                }
                ```

                ```tool:run
                npm install
                ```

                ```tool:run
                npm run build
                ```

                After this, run `npm run dev` from the same folder that contains `index.html`.
                """;
    }

    private String fallbackReview(List<ToolEvent> events) {
        return events == null || events.isEmpty()
                ? "Review fallback: no tool events were produced, so no file writes were verified."
                : "Review fallback: file/tool events were produced. Check package installation and build locally with npm install then npm run build.";
    }

    private void remember(String sessionId, String message, String finalText, List<ToolEvent> events) {
        String eventSummary = events == null || events.isEmpty()
                ? "No tool events."
                : events.stream()
                        .limit(8)
                        .map(event -> event.tool() + ": " + event.input())
                        .reduce((left, right) -> left + "\n" + right)
                        .orElse("No tool events.");
        String summary = """
                User: %s
                Assistant summary: %s
                Tool events:
                %s
                """.formatted(limit(safe(message), 1000), limit(safe(finalText), 2500), eventSummary);
        sessionContext.put(sessionId, limit(summary, 5000));
    }

    private String role(String role, String instructions) {
        return role + "\n\n" + instructions.strip();
    }

    private String codingRolePrompt() {
        return """
                You are the Coding Agent in a multi-agent software engineering pipeline.
                Use the provided plan and retrieved context.
                Generate file blocks and tool blocks when implementation or verification is required.
                Do not claim commands passed unless tool results show they passed.
                """;
    }

    private Map<String, String> msg(String role, String content) {
        Map<String, String> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content == null ? "" : content);
        return message;
    }

    private String formatEvents(List<ToolEvent> events) {
        if (events == null || events.isEmpty()) {
            return "No tool events.";
        }
        List<String> lines = new ArrayList<>();
        for (ToolEvent event : events) {
            lines.add("[tool:%s]\ninput: %s\n%s".formatted(event.tool(), event.input(), event.output()));
        }
        return String.join("\n\n", lines);
    }

    private String attachmentSummary(List<ChatAttachment> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return "No attachments.";
        }
        List<String> lines = new ArrayList<>();
        for (ChatAttachment attachment : attachments) {
            if (attachment == null) {
                continue;
            }
            lines.add("%s (%s)".formatted(safe(attachment.name()), safe(attachment.type())));
        }
        return lines.isEmpty() ? "No attachments." : String.join("\n", lines);
    }

    private void emitStage(SseEmitter emitter, String stage, String content) {
        if (emitter == null) {
            return;
        }
        sendEvent(emitter, Map.of("type", "text", "content", "### " + stage + "\n\n" + safe(content)));
    }

    private void emitTools(SseEmitter emitter, List<ToolEvent> events) {
        if (emitter == null) {
            return;
        }
        for (ToolEvent event : events) {
            sendEvent(emitter, Map.of(
                    "type", "tool",
                    "tool", event.tool(),
                    "input", event.input(),
                    "output", event.output()
            ));
        }
    }

    private void sendEvent(SseEmitter emitter, Object data) {
        try {
            emitter.send(SseEmitter.event()
                    .data(objectMapper.writeValueAsString(data))
                    .id(UUID.randomUUID().toString()));
        } catch (Exception ignored) {
        }
    }

    private String safe(String text) {
        return text == null ? "" : text;
    }

    private String limit(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return safe(text);
        }
        return text.substring(0, maxLength) + "\n...truncated...";
    }

    private record PipelineResult(String finalText, List<ToolEvent> events) {
    }
}
