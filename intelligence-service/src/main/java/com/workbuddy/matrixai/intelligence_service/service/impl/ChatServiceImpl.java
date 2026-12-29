package com.workbuddy.matrixai.intelligence_service.service.impl;

import com.workbuddy.matrixai.common_lib.security.AuthUtil;
import com.workbuddy.matrixai.intelligence_service.dto.chat.ChatResponse;
import com.workbuddy.matrixai.intelligence_service.entity.ChatMessage;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSession;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSessionId;
import com.workbuddy.matrixai.intelligence_service.mapper.ChatMapper;
import com.workbuddy.matrixai.intelligence_service.repository.ChatEventRepository;
import com.workbuddy.matrixai.intelligence_service.repository.ChatMessageRepository;
import com.workbuddy.matrixai.intelligence_service.repository.ChatSessionRepository;
import com.workbuddy.matrixai.intelligence_service.service.ChatService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatServiceImpl implements ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatSessionRepository chatSessionRepository;
    private final ChatEventRepository chatEventRepository;
    private final AuthUtil authUtil;
    private final ChatMapper chatMapper;

    @Override
    public List<ChatResponse> getProjectChatHistory(Long projectId) {
        Long userId = authUtil.getCurrentUserId();

        ChatSession chatSession = chatSessionRepository.getReferenceById(
                new ChatSessionId(projectId, userId)
        );

        List<ChatMessage> chatMessageList = chatMessageRepository.findByChatSession(chatSession);

        return chatMapper.fromListOfChatMessage(chatMessageList);
    }

    @Override
    @Transactional
    public void deleteProjectChatHistory(Long projectId) {
        Long userId = authUtil.getCurrentUserId();
        ChatSessionId chatSessionId = new ChatSessionId(projectId, userId);
        chatEventRepository.deleteByProjectId(projectId);
        chatMessageRepository.deleteByProjectId(projectId);
        chatSessionRepository.deleteByProjectId(projectId);
        chatEventRepository.deleteByChatSessionId(chatSessionId);
        log.info("Deleted chat history for project {}", projectId);
    }
}
