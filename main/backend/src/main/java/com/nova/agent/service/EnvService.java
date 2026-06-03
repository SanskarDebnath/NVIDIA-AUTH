package com.nova.agent.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class EnvService {
    private final Map<String, String> values = new HashMap<>();

    public EnvService() {
        Path workspaceRoot = workspaceRoot();
        load(workspaceRoot.resolve("backend").resolve(".env"));
        System.getenv().forEach(values::putIfAbsent);
    }

    public String get(String key) {
        return values.getOrDefault(key, "");
    }

    public String get(String key, String fallback) {
        String value = get(key);
        return value.isBlank() ? fallback : value;
    }

    public boolean getBoolean(String key, boolean fallback) {
        String value = get(key);
        if (value.isBlank()) {
            return fallback;
        }
        return List.of("1", "true", "yes", "y", "on").contains(value.trim().toLowerCase());
    }

    public int getInt(String key, int fallback) {
        String value = get(key);
        if (value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void load(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try {
            for (String rawLine : Files.readAllLines(path)) {
                String line = rawLine.trim();
                if (line.isBlank() || line.startsWith("#") || !line.contains("=")) {
                    continue;
                }
                String[] parts = line.split("=", 2);
                String key = parts[0].trim();
                String value = parts[1].trim().replaceAll("^['\"]|['\"]$", "");
                if (!key.isBlank()) {
                    values.putIfAbsent(key, value);
                }
            }
        } catch (IOException ignored) {
            // Missing or unreadable env files should not stop the app from booting.
        }
    }

    private Path workspaceRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (cwd.getFileName() != null && cwd.getFileName().toString().equalsIgnoreCase("backend")) {
            return cwd.getParent();
        }
        return cwd;
    }
}
