package com.workbuddy.matrixai.intelligence_service.controller;

import com.workbuddy.matrixai.intelligence_service.service.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1")
public class InternalChatController {

    private final ChatService chatService;

    @DeleteMapping("/projects/{projectId}/chat-history")
    public ResponseEntity<Void> deleteChatHistory(@PathVariable Long projectId) {
        chatService.deleteProjectChatHistory(projectId);
        return ResponseEntity.noContent().build();
    }
}
