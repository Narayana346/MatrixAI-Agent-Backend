package com.workbuddy.matrixai.intelligence_service.repository;

import com.workbuddy.matrixai.intelligence_service.entity.ChatMessage;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("""
            SELECT DISTINCT m FROM ChatMessage m
            LEFT JOIN FETCH m.events e
            WHERE m.chatSession = :chatSession
            ORDER BY m.createdAt ASC, e.sequenceOrder ASC
            """)
    List<ChatMessage> findByChatSession(ChatSession chatSession);

    // No events join - JpaChatMemory only needs role/content to replay history to the LLM,
    // and pulling events here would N+1 on every chat turn instead of just the history view.
    @Query("SELECT m FROM ChatMessage m WHERE m.chatSession = :chatSession")
    List<ChatMessage> findRecentByChatSession(ChatSession chatSession, Pageable pageable);

    @Modifying
    @Query("DELETE FROM ChatMessage m WHERE m.chatSession.id.projectId = :projectId")
    void deleteByProjectId(@Param("projectId") Long projectId);
}


//N+1 Query problem
// chat_messages Query 1
// chat_events with chat_message id: 1
// chat_events with chat_message id: 2
// chat_events with chat_message id: 3
// chat_events with chat_message id: 4
//..
// chat_events with chat_message id: N



