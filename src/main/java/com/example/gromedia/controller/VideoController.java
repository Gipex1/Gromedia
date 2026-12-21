package com.example.gromedia.controller;

import com.example.gromedia.dto.VideoDto;
import com.example.gromedia.model.Video;
import com.example.gromedia.service.S3StorageService;
import com.example.gromedia.service.VideoService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

@RestController
@RequestMapping("/api/videos")
public class VideoController {

    private final VideoService videoService;
    private final S3StorageService s3StorageService;

    public VideoController(VideoService videoService, S3StorageService s3StorageService) {
        this.videoService = videoService;
        this.s3StorageService = s3StorageService;
    }

    @GetMapping
    public List<VideoDto> list() {
        return videoService.list();
    }

    @GetMapping("/{id}")
    public VideoDto one(@PathVariable Long id) {
        return videoService.getDto(id);
    }

    @GetMapping("/{id}/stream")
    public void stream(
            @PathVariable Long id,
            @RequestHeader(value = "Range", required = false) String rangeHeader,
            HttpServletResponse response) throws IOException {

        Video v = videoService.get(id);
        String key = v.getFilename();

        long fileSize;
        try {
            fileSize = s3StorageService.headObject(key);
        } catch (Exception e) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        String mime = (v.getMimeType() != null && !v.getMimeType().isBlank())
                ? v.getMimeType() : "video/mp4";

        response.setContentType(mime);
        response.setHeader("Accept-Ranges", "bytes");

        long start = 0;
        long end = fileSize - 1;
        boolean partial = false;

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String spec = rangeHeader.substring(6).split(",")[0].trim();
            String[] parts = spec.split("-", -1);
            try {
                if (parts[0].isEmpty()) {
                    long suffix = Long.parseLong(parts[1]);
                    start = Math.max(0, fileSize - suffix);
                    end = fileSize - 1;
                } else {
                    start = Long.parseLong(parts[0]);
                    if (parts.length > 1 && !parts[1].isEmpty()) {
                        end = Long.parseLong(parts[1]);
                    }
                }
            } catch (NumberFormatException e) {
                response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                response.setHeader("Content-Range", "bytes */" + fileSize);
                return;
            }
            if (start < 0 || start >= fileSize || end < start) {
                response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                response.setHeader("Content-Range", "bytes */" + fileSize);
                return;
            }
            if (end >= fileSize) end = fileSize - 1;
            partial = true;
        }

        long length = end - start + 1;
        response.setHeader("Content-Length", String.valueOf(length));
        if (partial) {
            response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader("Content-Range", "bytes " + start + "-" + end + "/" + fileSize);
        } else {
            response.setStatus(HttpServletResponse.SC_OK);
        }

        try (var s3In = s3StorageService.getObjectRange(key, start, end);
             OutputStream out = response.getOutputStream()) {
            s3In.transferTo(out);
            out.flush();
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id, Authentication auth) {
        if (auth == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        try {
            Video v = videoService.get(id);
            if (!isAdmin && (v.getOwner() == null
                    || !v.getOwner().getUsername().equals(auth.getName()))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            s3StorageService.delete(v.getFilename());
            videoService.delete(id, auth.getName(), isAdmin);
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }
}