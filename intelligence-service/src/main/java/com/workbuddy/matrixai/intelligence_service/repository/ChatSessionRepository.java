package com.workbuddy.matrixai.intelligence_service.repository;

import com.workbuddy.matrixai.intelligence_service.entity.ChatSession;
import com.workbuddy.matrixai.intelligence_service.entity.ChatSessionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatSessionRepository extends JpaRepository<ChatSession, ChatSessionId> {

    @Modifying
    @Query("DELETE FROM ChatSession s WHERE s.id.projectId = :projectId")
    void deleteByProjectId(@Param("projectId") Long projectId);
}
