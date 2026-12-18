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
    public ResponseEntity<?> stream(
            @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader)
            throws IOException {

        Video v = videoService.get(id);
        Path path = videoService.resolveFile(v);
        if (!Files.exists(path)) {
            return ResponseEntity.notFound().build();
        }

        Resource resource = new FileSystemResource(path);
        long size = Files.size(path);
        String mime = (v.getMimeType() != null && !v.getMimeType().isBlank())
                ? v.getMimeType() : "video/mp4";
        MediaType mediaType = MediaType.parseMediaType(mime);

        // Без Range — отдаём файл целиком (200 OK)
        if (rangeHeader == null || rangeHeader.isBlank()) {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .contentLength(size)
                    .body(resource);
        }

        // С Range — отдаём кусок через ResourceRegion (206), заголовки пусть ставит Spring
        try {
            HttpRange range = HttpRange.parseRanges(rangeHeader).get(0);
            long start = range.getRangeStart(size);
            long end = range.getRangeEnd(size);
            long length = end - start + 1;

            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                    .contentType(mediaType)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .body(new ResourceRegion(resource, start, length));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE).build();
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
