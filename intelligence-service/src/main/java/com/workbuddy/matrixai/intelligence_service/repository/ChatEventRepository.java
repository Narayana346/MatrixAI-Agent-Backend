package com.workbuddy.matrixai.intelligence_service.repository;

import com.workbuddy.matrixai.intelligence_service.entity.ChatEvent;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSessionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ChatEventRepository extends JpaRepository<ChatEvent, Long> {
    Optional<ChatEvent> findBySagaId(String s);

    @Modifying
    @Query("DELETE FROM ChatEvent e WHERE e.chatMessage.chatSession.id.projectId = :projectId")
    void deleteByProjectId(@Param("projectId") Long projectId);

    @Modifying
    @Query("DELETE FROM ChatEvent e WHERE e.chatMessage.chatSession.id = :chatSessionId")
    void deleteByChatSessionId(@Param("chatSessionId") ChatSessionId chatSessionId);
}
