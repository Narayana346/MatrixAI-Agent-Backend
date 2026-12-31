package com.workbuddy.matrixai.common_lib.dto;

public record FileWriteRequest(
        String path,
        String content
) {
}
