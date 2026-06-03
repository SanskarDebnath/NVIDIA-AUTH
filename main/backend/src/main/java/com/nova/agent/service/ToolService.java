package com.nova.agent.service;

import com.nova.agent.model.ToolEvent;
import com.nova.agent.model.ToolRequest;
import org.springframework.stereotype.Service;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Service
public class ToolService {
    private static final Set<String> IGNORED_PARTS = Set.of(".git", "__pycache__", "node_modules", ".venv", "venv", "target", "dist");
    private static final Set<String> DANGEROUS_COMMANDS = Set.of("del", "erase", "format", "move", "rd", "remove-item", "ren", "rename", "rmdir", "rm");
    private static final Set<String> DANGEROUS_MARKERS = Set.of("&&", "||", ";", "|", ">", ">>", "<", "$(", "`");
    private static final Set<String> READ_ONLY_SQL = Set.of("select", "show", "explain", "with");

    private final PathService pathService;
    private final EnvService envService;

    public ToolService(PathService pathService, EnvService envService) {
        this.pathService = pathService;
        this.envService = envService;
    }

    public List<ToolEvent> saveFiles(List<ToolParser.FileBlock> files) {
        List<ToolEvent> events = new ArrayList<>();
        for (ToolParser.FileBlock file : files) {
            try {
                Path target = pathService.resolve(file.path());
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.content(), StandardCharsets.UTF_8);
                events.add(new ToolEvent("file", file.path(), "Saved " + target));
            } catch (Exception error) {
                events.add(new ToolEvent("file", file.path(), "Skipped: " + error.getMessage()));
            }
        }
        return events;
    }

    public List<ToolEvent> runTools(List<ToolRequest> requests) {
        List<ToolEvent> events = new ArrayList<>();
        for (ToolRequest request : requests) {
            events.add(new ToolEvent(request.name(), request.input(), runOne(request)));
        }
        return events;
    }

    public String listFiles(String pattern) {
        String effectivePattern = pattern == null || pattern.isBlank() ? "*" : pattern;
        try (Stream<Path> stream = Files.walk(pathService.projectRoot())) {
            List<String> files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> !ignored(path))
                    .filter(path -> pathService.projectRoot().getFileSystem().getPathMatcher("glob:" + effectivePattern)
                            .matches(path.getFileName()))
                    .map(path -> pathService.projectRoot().relativize(path).toString())
                    .limit(300)
                    .toList();
            return files.isEmpty() ? "No files found." : String.join("\n", files);
        } catch (IOException error) {
            return "List error: " + error.getMessage();
        }
    }

    public String createFolder(String relativePath) {
        try {
            Path target = pathService.resolve(relativePath);
            if (Files.exists(target) && !Files.isDirectory(target)) {
                return "Cannot create folder because a file exists: " + target;
            }
            Files.createDirectories(target);
            return "Created folder: " + target;
        } catch (Exception error) {
            return "Folder error: " + error.getMessage();
        }
    }

    public String readFile(String relativePath) {
        try {
            Path target = pathService.resolve(relativePath);
            if (!Files.isRegularFile(target)) {
                return "File not found: " + relativePath;
            }
            String text = Files.readString(target, StandardCharsets.UTF_8);
            return text.length() > 16000 ? text.substring(0, 16000) : text;
        } catch (Exception error) {
            return "Read error: " + error.getMessage();
        }
    }

    public String searchText(String query) {
        if (query == null || query.isBlank()) {
            return "Search query was empty.";
        }
        String lowered = query.toLowerCase();
        List<String> matches = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(pathService.projectRoot())) {
            for (Path path : stream.filter(Files::isRegularFile).filter(path -> !ignored(path)).toList()) {
                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                for (int index = 0; index < lines.size(); index++) {
                    if (lines.get(index).toLowerCase().contains(lowered)) {
                        matches.add(pathService.projectRoot().relativize(path) + ":" + (index + 1) + ": " + lines.get(index).trim());
                        if (matches.size() >= 150) {
                            return String.join("\n", matches);
                        }
                    }
                }
            }
            return matches.isEmpty() ? "No matches found." : String.join("\n", matches);
        } catch (Exception error) {
            return "Search error: " + error.getMessage();
        }
    }

    public String deletePath(String relativePath) {
        try {
            Path target = pathService.resolve(relativePath);
            if (target.equals(pathService.projectRoot())) {
                return "Blocked delete: cannot delete the project folder itself.";
            }
            if (!Files.exists(target)) {
                return "Nothing to delete: " + relativePath;
            }
            if (Files.isDirectory(target)) {
                Files.walkFileTree(target, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                        Files.delete(dir);
                        return FileVisitResult.CONTINUE;
                    }
                });
                return "Deleted folder: " + target;
            }
            Files.delete(target);
            return "Deleted file: " + target;
        } catch (Exception error) {
            return "Delete error: " + error.getMessage();
        }
    }

    public String openFile(String relativePath) {
        try {
            Path target = pathService.resolve(relativePath);
            if (!Files.isRegularFile(target)) {
                return "File not found: " + relativePath;
            }
            if (!Desktop.isDesktopSupported()) {
                return "Desktop open is not supported on this system.";
            }
            Desktop.getDesktop().browse(target.toUri());
            return "Opened in browser: " + target;
        } catch (Exception error) {
            return "Open error: " + error.getMessage();
        }
    }

    public String runCommand(String command) {
        if (!isSafeCommand(command)) {
            return "Blocked unsafe command: " + command;
        }
        if (isLongRunningCommand(command)) {
            return "Automatically redirected to background execution: " + startCommand(command);
        }
        int timeoutSeconds = envService.getInt("COMMAND_TIMEOUT_SECONDS", 30);
        ProcessBuilder builder = shell(command);
        builder.directory(pathService.projectRoot().toFile());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            Thread readerThread = new Thread(() -> {
                try (java.io.InputStream is = process.getInputStream()) {
                    byte[] bytes = new byte[4096];
                    int read;
                    while ((read = is.read(bytes)) != -1) {
                        buffer.write(bytes, 0, read);
                    }
                } catch (Exception ignored) {}
            });
            readerThread.start();

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                try {
                    process.descendants().forEach(ph -> {
                        try {
                            ph.destroyForcibly();
                        } catch (Exception ignored) {}
                    });
                } catch (Exception ignored) {}
                process.destroyForcibly();
                try {
                    readerThread.interrupt();
                } catch (Exception ignored) {}
                return "Command timed out after " + timeoutSeconds + " seconds: " + command;
            }
            
            try {
                readerThread.join(2000);
            } catch (Exception ignored) {}
            
            String outStr = buffer.toString(StandardCharsets.UTF_8).trim();
            String output = "$ " + command + "\nexit_code=" + process.exitValue();
            if (!outStr.isBlank()) {
                output += "\n" + outStr;
            }
            return output.length() > 16000 ? output.substring(0, 16000) : output;
        } catch (Exception error) {
            return "Command error: " + error.getMessage();
        }
    }


    public String startCommand(String command) {
        if (!isSafeCommand(command)) {
            return "Blocked unsafe start command: " + command;
        }
        try {
            if (System.getProperty("os.name").toLowerCase().contains("win")) {
                new ProcessBuilder("cmd", "/c", "start", "cmd", "/k", command)
                        .directory(pathService.projectRoot().toFile())
                        .start();
                return "Opened Command Prompt and started: " + command;
            }
            new ProcessBuilder("sh", "-c", command)
                    .directory(pathService.projectRoot().toFile())
                    .start();
            return "Started command in background: " + command;
        } catch (Exception error) {
            return "Start error: " + error.getMessage();
        }
    }

    public String queryPostgres(String sql) {
        if (sql == null || sql.isBlank()) {
            return "SQL query was empty.";
        }
        String firstWord = sql.trim().split("\\s+", 2)[0].toLowerCase();
        if (!envService.getBoolean("AUTO_DB_WRITE", false) && !READ_ONLY_SQL.contains(firstWord)) {
            return "Blocked SQL write. Set AUTO_DB_WRITE=true in .env to allow writes.";
        }
        try (Connection connection = DriverManager.getConnection(jdbcUrl(), dbUser(), dbPassword());
             Statement statement = connection.createStatement()) {
            boolean hasRows = statement.execute(sql);
            if (!hasRows) {
                return "SQL executed. Rows affected: " + statement.getUpdateCount();
            }
            ResultSet resultSet = statement.getResultSet();
            ResultSetMetaData meta = resultSet.getMetaData();
            List<String> lines = new ArrayList<>();
            List<String> columns = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                columns.add(meta.getColumnName(i));
            }
            lines.add(String.join(" | ", columns));
            int count = 0;
            while (resultSet.next() && count < 50) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    row.add(String.valueOf(resultSet.getObject(i)));
                }
                lines.add(String.join(" | ", row));
                count++;
            }
            return String.join("\n", lines);
        } catch (Exception error) {
            return "SQL error: " + error.getMessage();
        }
    }

    private String runOne(ToolRequest request) {
        return switch (request.name()) {
            case "list" -> listFiles(request.input());
            case "folder", "mkdir" -> createFolder(request.input());
            case "read" -> readFile(request.input());
            case "search" -> searchText(request.input());
            case "delete" -> deletePath(request.input());
            case "open", "browser" -> openFile(request.input());
            case "sql", "postgres", "db" -> queryPostgres(request.input());
            case "run" -> runCommand(request.input());
            case "start", "serve" -> startCommand(request.input());
            default -> "Unknown tool: " + request.name();
        };
    }

    private boolean ignored(Path path) {
        for (Path part : path) {
            if (IGNORED_PARTS.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private boolean isSafeCommand(String command) {
        if (command == null || command.isBlank()) {
            return false;
        }
        String lowered = command.trim().toLowerCase();
        
        // Block strict dangerous markers (redirections, pipes, subshells, OR chains)
        Set<String> strictMarkers = Set.of("||", ";", "|", ">", ">>", "<", "$(", "`");
        if (strictMarkers.stream().anyMatch(lowered::contains)) {
            return false;
        }
        
        // Split by sequential execution operators: && or &
        String[] parts = lowered.split("&&|&");
        for (String part : parts) {
            String trimmedPart = part.trim();
            if (trimmedPart.isEmpty()) {
                continue;
            }
            String firstWord = trimmedPart.split("\\s+")[0];
            if (DANGEROUS_COMMANDS.contains(firstWord)) {
                return false;
            }
        }
        return true;
    }

    private boolean isLongRunningCommand(String command) {
        if (command == null) {
            return false;
        }
        String lowered = command.trim().toLowerCase();
        
        // Check for specific commands or flags
        if (lowered.contains("vite")) {
            // vite build / vite preview / vite optimize are short-lived
            if (lowered.contains("build") || lowered.contains("preview") || lowered.contains("optimize")) {
                return false;
            }
            return true;
        }
        
        return lowered.contains("run dev") ||
               lowered.contains("run-script dev") ||
               lowered.contains("npm start") ||
               lowered.contains("npm run start") ||
               lowered.contains("yarn start") ||
               lowered.contains("yarn dev") ||
               lowered.contains("pnpm start") ||
               lowered.contains("pnpm dev") ||
               lowered.contains("next dev") ||
               lowered.contains("react-scripts start") ||
               lowered.contains("nodemon") ||
               lowered.contains("runserver") ||
               lowered.contains("flask run") ||
               lowered.contains("ng serve") ||
               lowered.contains("webpack serve") ||
               lowered.contains("webpack-dev-server") ||
               lowered.contains("http-server") ||
               lowered.contains("spring-boot:run") ||
               lowered.contains("bootrun") ||
               lowered.contains("rails server") ||
               lowered.contains("rails s");
    }

    private ProcessBuilder shell(String command) {
        if (System.getProperty("os.name").toLowerCase().contains("win")) {
            return new ProcessBuilder("cmd", "/c", command);
        }
        return new ProcessBuilder("sh", "-c", command);
    }

    private String jdbcUrl() {
        String databaseUrl = envService.get("DATABASE_URL");
        if (!databaseUrl.isBlank()) {
            return databaseUrl;
        }
        String host = envService.get("PGHOST", "localhost");
        String port = envService.get("PGPORT", "5432");
        String database = envService.get("PGDATABASE");
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }

    private String dbUser() {
        return envService.get("PGUSER");
    }

    private String dbPassword() {
        return envService.get("PGPASSWORD");
    }
}
