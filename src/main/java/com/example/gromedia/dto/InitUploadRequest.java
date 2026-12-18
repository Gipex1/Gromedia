package com.example.gromedia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record InitUploadRequest(
        @NotBlank String originalName,
        @NotBlank String mimeType,
        @Positive Long totalSize,
        @Positive Long chunkSize
) {
}
