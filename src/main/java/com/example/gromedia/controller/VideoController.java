package com.example.gromedia.controller;

import com.example.gromedia.dto.VideoDto;
import com.example.gromedia.model.Video;
import com.example.gromedia.service.VideoService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;
import java.io.OutputStream;
import java.io.RandomAccessFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/videos")
public class VideoController {
    private final VideoService videoService;

    public VideoController(VideoService videoService) {
        this.videoService = videoService;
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
        Path path = videoService.resolveFile(v);
        if (!Files.exists(path)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        long fileSize = Files.size(path);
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

        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r")) {
            raf.seek(start);
            byte[] buffer = new byte[64 * 1024];
            long remaining = length;
            OutputStream out = response.getOutputStream();
            while (remaining > 0) {
                int toRead = (int) Math.min(buffer.length, remaining);
                int read = raf.read(buffer, 0, toRead);
                if (read == -1) break;
                out.write(buffer, 0, read);
                remaining -= read;
            }
            out.flush();
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id, Authentication auth,
                                    @AuthenticationPrincipal UserDetails authenticatedPrincipal){
        if (auth == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        try{
            videoService.delete(id, auth.getName(), isAdmin);
            return ResponseEntity.noContent().build();
        }catch (SecurityException e){
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }catch (Exception e){
            return ResponseEntity.notFound().build();
        }
    }
}
