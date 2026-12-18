package com.example.gromedia.controller;

import com.example.gromedia.dto.CompleteUploadRequest;
import com.example.gromedia.dto.InitUploadRequest;
import com.example.gromedia.dto.InitUploadResponse;
import com.example.gromedia.service.ChunkUploadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;


@RestController
@RequestMapping("/api/upload")
public class UploadController {
    private final ChunkUploadService chunkUploadService;

    public UploadController(ChunkUploadService chunkUploadService) {
        this.chunkUploadService = chunkUploadService;
    }

    @PostMapping("/init")
    public InitUploadResponse init(@Valid @RequestBody InitUploadRequest req, Authentication auth) throws IOException{
        return chunkUploadService.init(req, auth != null ? auth.getName() : null);
    }

    @PostMapping("/{uploadId}/chunk/{index}")
    public ResponseEntity<?> chunk(@PathVariable String uploadId,
                                   @PathVariable int index,
                                   @RequestPart("file") MultipartFile file) throws IOException{
        chunkUploadService.saveChunk(uploadId, index, file);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{uploadId}/complete")
    public ResponseEntity<?> complete(@PathVariable String uploadId,
                                      @RequestBody(required = false) CompleteUploadRequest req,
                                      Authentication auth) throws IOException {
        String title = req != null ? req.title() : null;
        Long videoId = chunkUploadService.complete(uploadId, title, auth != null ? auth.getName() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("videoId", videoId));
    }
}
