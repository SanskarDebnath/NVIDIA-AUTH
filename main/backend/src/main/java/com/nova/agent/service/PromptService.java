package com.nova.agent.service;

import org.springframework.stereotype.Service;

@Service
public class PromptService {
    private final EnvService envService;

    public PromptService(EnvService envService) {
        this.envService = envService;
    }

    public String assistantName() {
        return envService.get("ASSISTANT_NAME", "Yukti Playbox");
    }

    public String systemPrompt() {
        return """
                Your name is %s. You are a browser-based local coding agent.
                Keep answers concise unless the user asks for detail.
                You are connected to local project tools. When you need a tool, output the fenced tool block exactly, then wait for tool results.
                When the user asks you to create or update a file, include each file as:
                ```file:relative/path.ext
                file contents here
                ```
                Use only relative paths inside the currently selected workspace folder.

                Available tools:
                ```tool:list
                *.py
                ```
                ```tool:folder
                relative/folder-name
                ```
                ```tool:read
                relative/path.ext
                ```
                ```tool:search
                text to find
                ```
                ```tool:delete
                relative/path.ext
                ```
                ```tool:open
                index.html
                ```
                ```tool:sql
                SELECT * FROM table_name LIMIT 10;
                ```
                ```tool:run
                npm run build
                ```
                ```tool:start
                npm run dev
                ```

                IMPORTANT FOR COMMANDS:
                Always run commands in non-interactive mode.
                - For npx, use `npx -y` or `npx --yes` (e.g., `npx -y create-react-app .`).
                - For npm create/init, use `-y`, `--yes`, or explicit templates (e.g., `npm init -y` or `npm create vite@latest my-app -- --template react`).
                - This prevents commands from hanging/prompting on the server console.

                Use run for build, test, install, migration, and debugging commands where you need output.
                If run returns an error, list the error, inspect relevant files, fix them, and run again.
                Use start for long-running servers or watchers.
                For HTML-only projects, create the file then use tool:open.
                For Node projects, use run for npm install/build and start for npm run dev/npm start.
                For Django, use run for pip install django/startproject/startapp/migrate, then start for runserver.
                """.formatted(assistantName());
    }
}
