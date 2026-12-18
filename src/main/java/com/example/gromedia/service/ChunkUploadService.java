package com.example.gromedia.service;

import com.example.gromedia.dto.InitUploadRequest;
import com.example.gromedia.dto.InitUploadResponse;
import com.example.gromedia.model.UploadTask;
import com.example.gromedia.model.User;
import com.example.gromedia.model.Video;
import com.example.gromedia.repository.UploadTaskRepository;
import com.example.gromedia.repository.VideoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ChunkUploadService {
    private final UploadTaskRepository tasks;
    private final VideoRepository videos;
    private final VideoService videoService;
    private final Path uploadsDir;
    private final Path tempDir;

    public ChunkUploadService(UploadTaskRepository tasks,
                              VideoRepository videos,
                              VideoService videoService,
                              @Value("${app.storage.uploads-dir}") String uploadsDir,
                              @Value("${app.storage.temp-dir}") String tempDir) throws IOException {
        this.tasks = tasks;
        this.videos = videos;
        this.videoService = videoService;
        this.uploadsDir = Paths.get(uploadsDir).toAbsolutePath().normalize();
        this.tempDir = Paths.get(tempDir).toAbsolutePath().normalize();
        Files.createDirectories(this.uploadsDir);
        Files.createDirectories(this.tempDir);
    }

    public InitUploadResponse init(InitUploadRequest req, String username) throws IOException{
        String uploadId = UUID.randomUUID().toString();
        int totalChunks = (int) Math.ceil((double) req.totalSize() / req.chunkSize());

        UploadTask task = new UploadTask();
        task.setId(uploadId);
        task.setOriginalName(req.originalName());
        task.setMimeType(req.mimeType());
        task.setTotalSize(req.totalSize());
        task.setChunkSize(req.chunkSize());
        task.setTotalChunks(totalChunks);
        task.setUploadedCount(0);
        task.setStatus("uploading");
        task.setOwner(videoService.findOwner(username));
        tasks.save(task);

        Files.createDirectories(tempDir.resolve(uploadId));
        return new InitUploadResponse(uploadId, totalChunks);
    }

    public void saveChunk(String uploadId, int index, MultipartFile file) throws IOException{
        UploadTask task = tasks.findById(uploadId).orElseThrow(() -> new IllegalArgumentException("upload not found"));
        if (!"iploading".equals(task.getStatus())){
            throw new IllegalStateException("upload closed");
        }

        Path dir = tempDir.resolve(uploadId);
        Files.createDirectories(dir);
        Path chunkPath = dir.resolve(String.valueOf(index));
        try(var in = file.getInputStream()){
            Files.copy(in, chunkPath, StandardCopyOption.REPLACE_EXISTING);
        }
        task.setUploadedCount(task.getUploadedCount() + 1);
        tasks.save(task);
    }

    public Long complete(String uploadId, String title, String username) throws IOException {
        UploadTask task = tasks.findById(uploadId)
                .orElseThrow(() -> new IllegalArgumentException("upload not found"));
        if (!"uploading".equals(task.getStatus())) {
            throw new IllegalStateException("upload closed");
        }

        Path dir = tempDir.resolve(uploadId);
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < task.getTotalChunks(); i++) {
            if (!Files.exists(dir.resolve(String.valueOf(i)))) {
                missing.add(i);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("missing chunks: " + missing);
        }

        String original = task.getOriginalName();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot) : "";
        String finalName = UUID.randomUUID() + ext;
        Path finalPath = uploadsDir.resolve(finalName);

        try (FileOutputStream fos = new FileOutputStream(finalPath.toFile());
             FileChannel out = fos.getChannel()) {
            for (int i = 0; i < task.getTotalChunks(); i++) {
                Path chunk = dir.resolve(String.valueOf(i));
                try (FileInputStream fis = new FileInputStream(chunk.toFile());
                     FileChannel in = fis.getChannel()) {
                    in.transferTo(0, in.size(), out);
                }
                Files.deleteIfExists(chunk);
            }
        }
        Files.deleteIfExists(dir);

        Video v = new Video();
        v.setTitle(title == null || title.isBlank() ? original : title);
        v.setFilename(finalName);
        v.setOriginalName(original);
        v.setMimeType(task.getMimeType());
        v.setSizeBytes(task.getTotalSize());
        v.setOwner(videoService.findOwner(username));
        v.setCreatedAt(OffsetDateTime.now());
        videos.save(v);

        task.setStatus("completed");
        task.setVideo(v);
        tasks.save(task);

        return v.getId();
    }
}
