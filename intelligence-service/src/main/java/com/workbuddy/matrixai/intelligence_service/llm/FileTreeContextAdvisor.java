package com.workbuddy.matrixai.intelligence_service.llm;

import com.workbuddy.matrixai.common_lib.dto.FileNode;
import com.workbuddy.matrixai.common_lib.security.AuthUtil;
import com.workbuddy.matrixai.intelligence_service.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class FileTreeContextAdvisor implements StreamAdvisor {

    // Caps how many paths get injected into every single turn's prompt unconditionally.
    // Beyond this, the per-turn cost of this advisor would grow with project size even on
    // turns that have nothing to do with most of those files - list_files/read_files can
    // still reach the rest on demand.
    private static final int MAX_FILES_IN_CONTEXT = 150;

    private final WorkspaceClient workspaceClient;
    private final AuthUtil authUtil;

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain streamAdvisorChain) {
        Map<String, Object> context = request.context();
        Long projectId = Long.parseLong(context.getOrDefault("projectId", 0).toString());
        String jwtToken = (String) context.get("jwtToken");

        log.info("Advisor request - FileTreeContextAdvisor - projectId: {}, messages: {}",
                projectId, request.prompt().getInstructions());

        ChatClientRequest augmentedChatClientRequest = augmentRequestWithFileTree(request, projectId, jwtToken);

        log.info("Advisor response - FileTreeContextAdvisor - projectId: {}, messages: {}",
                projectId, augmentedChatClientRequest.prompt().getInstructions());

        return streamAdvisorChain.nextStream(augmentedChatClientRequest);
    }

    private ChatClientRequest augmentRequestWithFileTree(ChatClientRequest request, Long projectId, String jwtToken) {

        List<Message> incomingMessages = request.prompt().getInstructions();

        Message systemMessage = incomingMessages.stream()
                .filter(m -> m.getMessageType() == MessageType.SYSTEM)
                .findFirst()
                .orElse(null);

        List<Message> userMessages = incomingMessages.stream()
                .filter(m -> m.getMessageType() != MessageType.SYSTEM)
                .toList();

        List<Message> allMessages = new ArrayList<>();

        // Add original system message
        if (systemMessage != null) {
            allMessages.add(systemMessage);
        }

        List<FileNode> fileTree = authUtil.runAs(jwtToken, () -> workspaceClient.getFileTree(projectId)).files();
        allMessages.add(new SystemMessage(buildFileTreeContext(fileTree)));

        allMessages.addAll(userMessages);

        return request
                .mutate()
                .prompt(new Prompt(allMessages, request.prompt().getOptions()))
                .build();
    }


    private String buildFileTreeContext(List<FileNode> fileTree) {
        if (fileTree.size() <= MAX_FILES_IN_CONTEXT) {
            return "\n\n ---- FILE_TREE ----\n" + fileTree;
        }

        List<FileNode> shown = fileTree.subList(0, MAX_FILES_IN_CONTEXT);
        int remaining = fileTree.size() - MAX_FILES_IN_CONTEXT;
        return "\n\n ---- FILE_TREE (showing " + MAX_FILES_IN_CONTEXT + " of " + fileTree.size() + " files) ----\n"
                + shown + "\n...and " + remaining + " more files - use list_files or read_files to reach them.";
    }

    @Override
    public String getName() {
        return "FileTreeContextAdvisor";
    }

    @Override
    public int getOrder() {
        return 0;
    }
}








