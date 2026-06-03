package com.nova.agent.controller;

import com.nova.agent.model.ChatRequest;
import com.nova.agent.model.ChatResponse;
import com.nova.agent.model.CommandRequest;
import com.nova.agent.model.FileRequest;
import com.nova.agent.model.FolderRequest;
import com.nova.agent.model.ProviderInfo;
import com.nova.agent.model.WorkspaceRequest;
import com.nova.agent.service.ChatSessionService;
import com.nova.agent.service.PathService;
import com.nova.agent.service.ProviderRegistry;
import com.nova.agent.service.ToolService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/api")
public class AgentController {
    private final ProviderRegistry providerRegistry;
    private final ChatSessionService chatSessionService;
    private final ToolService toolService;
    private final PathService pathService;

    public AgentController(
            ProviderRegistry providerRegistry,
            ChatSessionService chatSessionService,
            ToolService toolService,
            PathService pathService
    ) {
        this.providerRegistry = providerRegistry;
        this.chatSessionService = chatSessionService;
        this.toolService = toolService;
        this.pathService = pathService;
    }

    @GetMapping("/providers")
    public Map<String, List<ProviderInfo>> providers() {
        return Map.of("providers", providerRegistry.list());
    }

    @GetMapping("/files")
    public Map<String, List<String>> files(@RequestParam(defaultValue = "*") String pattern) {
        return Map.of("files", toolService.listFiles(pattern).lines().toList());
    }

    @GetMapping("/workspace")
    public Map<String, String> workspace() {
        return Map.of(
                "path", pathService.projectRoot().toString(),
                "defaultPath", pathService.defaultRoot().toString()
        );
    }

    @PostMapping("/workspace")
    public Map<String, String> workspace(@RequestBody WorkspaceRequest request) {
        return Map.of("path", pathService.setProjectRoot(request.path()).toString());
    }

    @PostMapping("/workspace/reset")
    public Map<String, String> resetWorkspace() {
        return Map.of("path", pathService.resetProjectRoot().toString());
    }

    @PostMapping("/workspace/choose")
    public Map<String, String> chooseWorkspace() {
        return Map.of("path", pathService.chooseProjectRoot().toString());
    }

    @GetMapping("/workspace/browse")
    public Map<String, Object> browseWorkspace(@RequestParam(required = false) String path) {
        return pathService.listDirectory(path);
    }


    @PostMapping(value = "/chat", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody ChatRequest request) {
        SseEmitter emitter = new SseEmitter(180000L); // 3 minutes timeout
        
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                chatSessionService.chatStream(request.sessionId(), request.provider(), request.message(), request.attachments(), emitter);
            } catch (Exception e) {
                try {
                    emitter.completeWithError(e);
                } catch (Exception ignored) {}
            }
        });
        
        return emitter;
    }

    @PostMapping("/folder")
    public Map<String, String> folder(@RequestBody FolderRequest request) {
        return Map.of("result", toolService.createFolder(request.path()));
    }

    @PostMapping("/command")
    public Map<String, String> command(@RequestBody CommandRequest request) {
        String result = request.start()
                ? toolService.startCommand(request.command())
                : toolService.runCommand(request.command());
        return Map.of("result", result);
    }

    @PostMapping("/open")
    public Map<String, String> open(@RequestBody FileRequest request) {
        return Map.of("result", toolService.openFile(request.path()));
    }
}
