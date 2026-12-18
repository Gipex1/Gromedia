package com.example.gromedia.dto;

public record InitUploadResponse(
        String uploadId,
        int totalChunks
) {
}
