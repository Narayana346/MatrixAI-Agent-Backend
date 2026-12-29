package com.workbuddy.matrixai.workspace_service.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "intelligence-service", path = "/intelligence", url="${INTELLIGENCE_SERVICE_URI:}")
public interface IntelligenceClient {

    @DeleteMapping("/internal/v1/projects/{projectId}/chat-history")
    void deleteProjectChatHistory(@PathVariable("projectId") Long projectId);
}
