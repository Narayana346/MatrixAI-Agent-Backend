package com.workbuddy.matrixai.intelligence_service.llm;

import com.workbuddy.matrixai.common_lib.dto.FileNode;
import com.workbuddy.matrixai.common_lib.dto.FileTreeDto;
import com.workbuddy.matrixai.common_lib.dto.FileWriteRequest;
import com.workbuddy.matrixai.common_lib.security.AuthUtil;
import com.workbuddy.matrixai.intelligence_service.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class CodeGenerationTools {

    private final Long projectId;
    private final WorkspaceClient workspaceClient;
    private final AuthUtil authUtil;
    private final String jwtToken;

    @Tool(name = "read_files",
            description = "Read file content. Paths must exist in FILE_TREE.")
    public List<String> readFiles(
            @ToolParam(description = "Relative paths, e.g. [\"src/App.tsx\"]")
            List<String> paths
    ) {
        log.info("Tool request - read_files - projectId: {}, paths: {}", projectId, paths);

        List<String> result = new ArrayList<>();

        for(String path: normalizePaths(paths)) {
            String cleanPath = normalizePath(path);

            String content = authUtil.runAs(jwtToken, () -> workspaceClient.getFileContent(projectId, cleanPath));

            log.info("Tool response - read_files - projectId: {}, path: {}, content: {}", projectId, cleanPath, content);

            result.add(String.format(
                    "--- START OF FILE: %s ---\n%s\n--- END OF FILE ---",
                    cleanPath, content
            ));

        }

        return result;
    }

    @Tool(name = "list_files",
            description = "List every file path in the project, without content.")
    public List<String> listFiles() {
        log.info("Tool request - list_files - projectId: {}", projectId);

        FileTreeDto tree = authUtil.runAs(jwtToken, () -> workspaceClient.getFileTree(projectId));
        List<String> paths = tree.files().stream().map(FileNode::path).toList();

        log.info("Tool response - list_files - projectId: {}, count: {}", projectId, paths.size());
        return paths;
    }

    @Tool(name = "search_in_file",
            description = "Return matching lines (with line numbers) for a substring in one file, instead of the whole file.")
    public List<String> searchInFile(
            @ToolParam(description = "Relative file path") String path,
            @ToolParam(description = "Case-sensitive substring to search for") String query
    ) {
        log.info("Tool request - search_in_file - projectId: {}, path: {}, query: {}", projectId, path, query);

        String cleanPath = normalizePath(path);
        String content = authUtil.runAs(jwtToken, () -> workspaceClient.getFileContent(projectId, cleanPath));

        List<String> matches = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains(query)) {
                matches.add((i + 1) + ": " + lines[i]);
            }
        }

        log.info("Tool response - search_in_file - projectId: {}, path: {}, matchCount: {}", projectId, cleanPath, matches.size());
        return matches.isEmpty()
                ? List.of("No matches for \"" + query + "\" in " + cleanPath)
                : matches;
    }

    @Tool(name = "create_file",
            description = "Create a new file with full content. Use replace_content or update_file to edit an existing file instead.")
    public String createFile(
            @ToolParam(description = "Relative path of the new file") String path,
            @ToolParam(description = "Full content of the new file") String content
    ) {
        log.info("Tool request - create_file - projectId: {}, path: {}", projectId, path);
        String cleanPath = normalizePath(path);
        writeFile(cleanPath, content);
        return "Created " + cleanPath;
    }

    @Tool(name = "update_file",
            description = "Overwrite an existing file with full new content. Token-expensive - prefer replace_content for small edits.")
    public String updateFile(
            @ToolParam(description = "Relative path of the file to overwrite") String path,
            @ToolParam(description = "New full content of the file") String content
    ) {
        log.info("Tool request - update_file - projectId: {}, path: {}", projectId, path);
        String cleanPath = normalizePath(path);
        writeFile(cleanPath, content);
        return "Updated " + cleanPath;
    }

    @Tool(name = "replace_content",
            description = "Replace one exact occurrence of old_text with new_text in an existing file. old_text must match exactly once, whitespace included - include enough context to make it unique.")
    public String replaceContent(
            @ToolParam(description = "Relative path of the file to edit") String path,
            @ToolParam(description = "Exact text to find; must occur exactly once in the file") String oldText,
            @ToolParam(description = "Text to replace it with") String newText
    ) {
        log.info("Tool request - replace_content - projectId: {}, path: {}", projectId, path);

        String cleanPath = normalizePath(path);
        String content = authUtil.runAs(jwtToken, () -> workspaceClient.getFileContent(projectId, cleanPath));

        int firstIndex = content.indexOf(oldText);
        if (firstIndex == -1) {
            throw new IllegalArgumentException("old_text not found in " + cleanPath);
        }
        if (content.indexOf(oldText, firstIndex + 1) != -1) {
            throw new IllegalArgumentException("old_text occurs more than once in " + cleanPath + " - include more surrounding context to make it unique");
        }

        String newContent = content.substring(0, firstIndex) + newText + content.substring(firstIndex + oldText.length());
        writeFile(cleanPath, newContent);

        log.info("Tool response - replace_content - projectId: {}, path: {}, status: applied", projectId, cleanPath);
        return "Replaced content in " + cleanPath;
    }

    @Tool(name = "delete_file",
            description = "Delete an existing file from the project.")
    public String deleteFile(
            @ToolParam(description = "Relative path of the file to delete") String path
    ) {
        log.info("Tool request - delete_file - projectId: {}, path: {}", projectId, path);

        String cleanPath = normalizePath(path);
        authUtil.runAs(jwtToken, () -> {
            workspaceClient.deleteFile(projectId, cleanPath);
            return null;
        });

        log.info("Tool response - delete_file - projectId: {}, path: {}, status: deleted", projectId, cleanPath);
        return "Deleted " + cleanPath;
    }

    private void writeFile(String cleanPath, String content) {
        authUtil.runAs(jwtToken, () -> {
            workspaceClient.saveFile(projectId, new FileWriteRequest(cleanPath, content));
            return null;
        });
    }

    private String normalizePath(String path) {
        return path.startsWith("/") ? path.substring(1) : path;
    }

    // Some local models (e.g. Llama-3.1 via llama.cpp) serialize a list argument as a
    // single Python-repr string (e.g. "['a.tsx', 'b.tsx']") instead of a real JSON array,
    // regardless of how the parameter is described. Jackson then binds it as a one-element
    // list containing that literal string rather than throwing, so unpack it defensively.
    private List<String> normalizePaths(List<String> paths) {
        if (paths.size() != 1) {
            return paths;
        }
        String single = paths.get(0).trim();
        if (!single.startsWith("[") || !single.endsWith("]")) {
            return paths;
        }
        List<String> unpacked = new ArrayList<>();
        for (String part : single.substring(1, single.length() - 1).split(",")) {
            String cleaned = part.trim().replaceAll("^['\"]|['\"]$", "");
            if (!cleaned.isEmpty()) {
                unpacked.add(cleaned);
            }
        }
        return unpacked.isEmpty() ? paths : unpacked;
    }
}
