package com.workbuddy.matrixai.intelligence_service.llm;

import com.workbuddy.matrixai.common_lib.enums.MessageRole;
import com.workbuddy.matrixai.intelligence_service.entity.ChatMessage;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSession;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSessionId;
import com.workbuddy.matrixai.intelligence_service.repository.ChatMessageRepository;
import com.workbuddy.matrixai.intelligence_service.repository.ChatSessionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Backs Spring AI's conversation history with the chat_messages table that
 * AiGenerationServiceImpl#finalizeChats already writes to on every turn, instead of a
 * second copy of the conversation in its own store.
 * <p>
 * add()/clear() are no-ops: finalizeChats is the system of record for a turn (it also
 * writes ChatEvents, token usage and triggers the file-storage saga), so replaying a
 * flattened copy of the conversation back into a generic memory store here would conflict
 * with - or duplicate - that richer persistence. get() always reads the latest committed
 * rows directly, capped to the most recent maxMessages so the prompt sent to the LLM
 * doesn't grow without bound as a chat session gets longer.
 */
@Slf4j
@Component
public class JpaChatMemory implements ChatMemory {

    // Full content once emitted inline via a <file> tag (the create-new-file fallback - see
    // PromptUtils) has already been written to storage; replaying it verbatim on every later
    // turn would resend that whole file as input tokens forever. Collapse it to a placeholder
    // instead - read_files can still fetch the real content if a later turn actually needs it.
    private static final Pattern FILE_TAG_PATTERN = Pattern.compile(
            "(<file path=\"([^\"]*)\">)([\\s\\S]*?)(</file>)",
            Pattern.CASE_INSENSITIVE
    );

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final int maxMessages;

    public JpaChatMemory(ChatSessionRepository chatSessionRepository,
                          ChatMessageRepository chatMessageRepository,
                          @Value("${ai.chat.memory.max-messages:20}") int maxMessages) {
        this.chatSessionRepository = chatSessionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.maxMessages = maxMessages;
    }

    @Override
    public void add(String conversationId, List<Message> messages) {
        // see class javadoc - finalizeChats already persisted this turn.
    }

    @Override
    public List<Message> get(String conversationId) {
        log.info("Advisor request - JpaChatMemory#get - conversationId: {}", conversationId);

        ChatSessionId id = parseConversationId(conversationId);
        if (id == null) {
            log.info("Advisor response - JpaChatMemory#get - conversationId: {}, messages: []", conversationId);
            return List.of();
        }

        ChatSession chatSession = chatSessionRepository.findById(id).orElse(null);
        if (chatSession == null) {
            log.info("Advisor response - JpaChatMemory#get - conversationId: {}, messages: []", conversationId);
            return List.of();
        }

        List<ChatMessage> recentDesc = chatMessageRepository.findRecentByChatSession(
                chatSession, PageRequest.of(0, maxMessages, Sort.by(Sort.Direction.DESC, "createdAt")));

        List<Message> history = new ArrayList<>(recentDesc.size());
        for (int i = recentDesc.size() - 1; i >= 0; i--) {
            Message message = toSpringAiMessage(recentDesc.get(i));
            if (message != null) {
                history.add(message);
            }
        }

        log.info("Advisor response - JpaChatMemory#get - conversationId: {}, messages: {}", conversationId, history);

        return history;
    }

    @Override
    public void clear(String conversationId) {
        // see class javadoc - deleting chat history is out of scope here.
    }

    private static Message toSpringAiMessage(ChatMessage chatMessage) {
        if (!StringUtils.hasText(chatMessage.getContent())) {
            return null;
        }
        if (chatMessage.getRole() == MessageRole.USER) {
            return new UserMessage(chatMessage.getContent());
        }
        if (chatMessage.getRole() == MessageRole.ASSISTANT) {
            return new AssistantMessage(compactFileTags(chatMessage.getContent()));
        }
        return null;
    }

    private static String compactFileTags(String content) {
        Matcher matcher = FILE_TAG_PATTERN.matcher(content);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String path = matcher.group(2);
            matcher.appendReplacement(result, Matcher.quoteReplacement(
                    "<file path=\"" + path + "\">[already written earlier this conversation - call read_files to view it]</file>"));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * conversationId is "{@code <projectId>:<userId>}" - see
     * AiGenerationServiceImpl#streamResponse, which is the only writer of this param.
     */
    private static ChatSessionId parseConversationId(String conversationId) {
        int separator = conversationId.indexOf(':');
        if (separator < 0) {
            return null;
        }
        try {
            long projectId = Long.parseLong(conversationId.substring(0, separator));
            long userId = Long.parseLong(conversationId.substring(separator + 1));
            return new ChatSessionId(projectId, userId);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
