package com.nova.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nova.agent.model.ToolRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ToolParser {
    public static final Pattern FILE_BLOCK = Pattern.compile(
            "```file:(?<path>[^\\n\\r]+)\\r?\\n(?<content>.*?)\\r?\\n```",
            Pattern.DOTALL
    );

    private static final Pattern TOOL_BLOCK = Pattern.compile(
            "```tool(:(?<name>[a-zA-Z0-9_-]+))?\\r?\\n(?<content>.*?)\\r?\\n```",
            Pattern.DOTALL
    );
    private static final Pattern JSON_OBJECT = Pattern.compile("\\{[^{}]*}", Pattern.DOTALL);

    private final ObjectMapper objectMapper;

    public ToolParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<FileBlock> fileBlocks(String text) {
        List<FileBlock> blocks = new ArrayList<>();
        Matcher matcher = FILE_BLOCK.matcher(text == null ? "" : text);
        while (matcher.find()) {
            blocks.add(new FileBlock(matcher.group("path").trim(), matcher.group("content")));
        }
        return blocks;
    }

    public List<ToolRequest> toolRequests(String text) {
        String safeText = text == null ? "" : text;
        List<ToolRequest> requests = new ArrayList<>();
        Matcher matcher = TOOL_BLOCK.matcher(safeText);
        while (matcher.find()) {
            String name = matcher.group("name");
            String content = matcher.group("content");
            if (content == null) {
                continue;
            }
            content = content.trim();
            
            if (name != null && !name.isBlank()) {
                requests.add(new ToolRequest(name.trim().toLowerCase(), content));
            } else {
                // Check if it's a JSON block
                if (content.startsWith("{") && content.endsWith("}")) {
                    try {
                        Map<String, Object> data = objectMapper.readValue(content, new TypeReference<>() {});
                        String jsonName = inferToolName(data);
                        String jsonInput = inferToolInput(jsonName, data);
                        if (jsonName != null && jsonInput != null) {
                            requests.add(new ToolRequest(jsonName.trim().toLowerCase(), jsonInput.trim()));
                            continue;
                        }
                    } catch (Exception ignored) {
                        // fallback to line parsing
                    }
                }
                
                // Fallback to: first line is tool name, rest is input
                String[] lines = content.split("\\r?\\n", 2);
                if (lines.length > 0) {
                    String parsedName = lines[0].trim().toLowerCase();
                    String parsedInput = lines.length > 1 ? lines[1].trim() : "";
                    if (isValidToolName(parsedName)) {
                        requests.add(new ToolRequest(parsedName, parsedInput));
                    }
                }
            }
        }
        requests.addAll(jsonToolRequests(safeText, requests));
        return requests;
    }

    private List<ToolRequest> jsonToolRequests(String text, List<ToolRequest> existing) {
        String scrubbed = TOOL_BLOCK.matcher(FILE_BLOCK.matcher(text).replaceAll("")).replaceAll("");
        List<ToolRequest> requests = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ToolRequest request : existing) {
            seen.add(request.name() + "\n" + request.input());
        }

        Matcher matcher = JSON_OBJECT.matcher(scrubbed);
        while (matcher.find()) {
            try {
                Map<String, Object> data = objectMapper.readValue(matcher.group(), new TypeReference<>() {
                });
                String name = inferToolName(data);
                if (name == null) {
                    continue;
                }
                String input = inferToolInput(name, data);
                if (input == null) {
                    continue;
                }
                ToolRequest request = new ToolRequest(name, input.trim());
                String key = request.name() + "\n" + request.input();
                if (seen.add(key)) {
                    requests.add(request);
                }
            } catch (Exception ignored) {
                // Non-tool JSON in model output is fine.
            }
        }
        return requests;
    }

    private boolean isValidToolName(String name) {
        return Set.of(
            "list", "folder", "mkdir", "read", "search", 
            "delete", "open", "browser", "sql", "postgres", 
            "db", "run", "start", "serve"
        ).contains(name);
    }

    private String inferToolName(Map<String, Object> data) {
        Object explicit = first(data, "tool", "action", "name");
        if (explicit != null) {
            String name = explicit.toString().trim().toLowerCase();
            if (isValidToolName(name)) {
                return name;
            }
        }

        if (data.containsKey("command") || data.containsKey("cmd")) {
            Object cmdVal = first(data, "command", "cmd");
            if (cmdVal != null) {
                String cmdStr = cmdVal.toString().toLowerCase();
                return cmdStr.contains("start") || cmdStr.contains("server") || cmdStr.contains("serve") ? "start" : "run";
            }
        }
        if (data.containsKey("sql")) {
            return "sql";
        }
        
        return null;
    }

    private String inferToolInput(String name, Map<String, Object> data) {
        Object value;
        if (Set.of("run", "start", "serve").contains(name)) {
            value = first(data, "command", "cmd", "input");
        } else if (Set.of("sql", "postgres", "db").contains(name)) {
            value = first(data, "sql", "query", "input");
        } else {
            value = first(data, "path", "file", "pattern", "query", "input");
        }
        return value == null ? "*" : value.toString();
    }

    private Object first(Map<String, Object> data, String... keys) {
        for (String key : keys) {
            Object value = data.get(key);
            if (value != null && !value.toString().isBlank()) {
                return value;
            }
        }
        return null;
    }

    public record FileBlock(String path, String content) {
    }
}

