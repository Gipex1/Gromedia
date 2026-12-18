package com.example.gromedia.dto;

import java.time.OffsetDateTime;

public record VideoDto(
        Long id,
        String title,
        String originalName,
        String mimeType,
        Long sizeBytes,
        OffsetDateTime createdAt,
        String streamUrl,
        Long ownerId
) { }
