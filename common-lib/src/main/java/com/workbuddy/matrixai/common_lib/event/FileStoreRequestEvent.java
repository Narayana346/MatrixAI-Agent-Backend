package com.workbuddy.matrixai.common_lib.event;

public record FileStoreRequestEvent(
        Long projectId,
        String sagaId,
        String filePath,
        String content,
        Long userId,
        // Saved file writes run on the Kafka listener thread, which has no JWT in
        // SecurityContextHolder - threaded through so AuthUtil#runAs can install one
        // for the @PreAuthorize check on ProjectFileService#saveFile.
        String jwtToken
) {}