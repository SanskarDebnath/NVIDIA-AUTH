package com.nova.agent.service;

import org.springframework.stereotype.Service;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class PathService {
    private final Path defaultRoot = detectProjectRoot();
    private volatile Path projectRoot = defaultRoot;

    public Path projectRoot() {
        return projectRoot;
    }

    public Path defaultRoot() {
        return defaultRoot;
    }

    public synchronized Path setProjectRoot(String folderPath) {
        if (folderPath == null || folderPath.isBlank()) {
            throw new IllegalArgumentException("Choose a folder first.");
        }
        Path nextRoot = Path.of(folderPath).toAbsolutePath().normalize();
        if (!Files.isDirectory(nextRoot)) {
            throw new IllegalArgumentException("Folder does not exist: " + nextRoot);
        }
        projectRoot = nextRoot;
        return projectRoot;
    }

    public synchronized Path resetProjectRoot() {
        projectRoot = defaultRoot;
        return projectRoot;
    }

    public Path chooseProjectRoot() {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Folder chooser is not available in a headless environment.");
        }

        AtomicReference<Path> selectedPath = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser(projectRoot.toFile());
                chooser.setDialogTitle("Select Yukti Playbox workspace folder");
                chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                chooser.setAcceptAllFileFilterUsed(false);
                int result = chooser.showOpenDialog(null);
                if (result == JFileChooser.APPROVE_OPTION) {
                    selectedPath.set(chooser.getSelectedFile().toPath());
                }
            });
        } catch (Exception error) {
            throw new IllegalStateException("Could not open folder chooser: " + error.getMessage(), error);
        }

        Path selected = selectedPath.get();
        return selected == null ? projectRoot : setProjectRoot(selected.toString());
    }

    public synchronized java.util.Map<String, Object> listDirectory(String targetPathStr) {
        java.nio.file.Path targetPath;
        if (targetPathStr == null || targetPathStr.isBlank()) {
            targetPath = projectRoot;
        } else {
            targetPath = java.nio.file.Path.of(targetPathStr).toAbsolutePath().normalize();
        }

        java.util.Map<String, Object> result = new java.util.HashMap<>();
        result.put("currentPath", targetPath.toString());
        
        java.nio.file.Path parent = targetPath.getParent();
        result.put("parentPath", parent != null ? parent.toString() : null);

        java.util.List<java.util.Map<String, String>> folders = new java.util.ArrayList<>();
        try {
            if (java.nio.file.Files.isDirectory(targetPath)) {
                try (java.util.stream.Stream<java.nio.file.Path> stream = java.nio.file.Files.list(targetPath)) {
                    stream.filter(java.nio.file.Files::isDirectory)
                          .forEach(p -> {
                              try {
                                  if (!java.nio.file.Files.isHidden(p)) {
                                      java.util.Map<String, String> item = new java.util.HashMap<>();
                                      item.put("name", p.getFileName().toString());
                                      item.put("path", p.toString());
                                      folders.add(item);
                                  }
                              } catch (Exception ignored) {
                                  java.util.Map<String, String> item = new java.util.HashMap<>();
                                  item.put("name", p.getFileName().toString());
                                  item.put("path", p.toString());
                                  folders.add(item);
                              }
                          });
                }
            }
        } catch (Exception e) {
            result.put("error", e.getMessage());
        }
        
        folders.sort((a, b) -> a.get("name").compareToIgnoreCase(b.get("name")));
        result.put("folders", folders);

        java.util.List<String> roots = new java.util.ArrayList<>();
        for (java.io.File root : java.io.File.listRoots()) {
            roots.add(root.getAbsolutePath());
        }
        result.put("roots", roots);

        return result;
    }


    public Path resolve(String relativePath) {
        Path target = projectRoot.resolve(relativePath == null ? "" : relativePath).toAbsolutePath().normalize();
        if (!target.startsWith(projectRoot)) {
            throw new IllegalArgumentException("Path must stay inside the selected workspace folder.");
        }
        return target;
    }

    private Path detectProjectRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (cwd.getFileName() != null && cwd.getFileName().toString().equalsIgnoreCase("backend")) {
            return cwd.getParent();
        }
        return cwd;
    }
}
