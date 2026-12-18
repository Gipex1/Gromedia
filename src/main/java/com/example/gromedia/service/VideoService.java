package com.example.gromedia.service;

import com.example.gromedia.dto.VideoDto;
import com.example.gromedia.model.User;
import com.example.gromedia.model.Video;
import com.example.gromedia.repository.UserRepository;
import com.example.gromedia.repository.VideoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

@Service
public class VideoService {
    private final VideoRepository videoRepository;
    private final UserRepository userRepository;
    private final Path uploadsDir;

    public VideoService(VideoRepository videoRepository,
                        UserRepository userRepository,
                        @Value("${app.storage.uploads-dir}") String uploadDir) throws IOException {
        this.videoRepository = videoRepository;
        this.userRepository = userRepository;
        this.uploadsDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Files.createDirectories(this.uploadsDir);
    }

    public List<VideoDto> list(){
        return videoRepository.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    public Video get(Long id){
        return videoRepository.findById(id).orElseThrow();
    }

    public VideoDto getDto(Long id){
        return toDto(get(id));
    }

    public Path resolveFile(Video v){
        return uploadsDir.resolve(v.getFilename());
    }

    public void delete(Long id, String username, boolean isAdmin){
        Video v = get(id);
        if (!isAdmin && (v.getOwner() == null || !v.getOwner().getUsername().equals(username))){
            throw new SecurityException("not owner");
        }
        try{
            Files.deleteIfExists(resolveFile(v));
        }catch (IOException ignored){}
        videoRepository.delete(v);
    }

    public VideoDto toDto(Video v){
        return new VideoDto(
                v.getId(),
                v.getTitle(),
                v.getOriginalName(),
                v.getMimeType(),
                v.getSizeBytes(),
                v.getCreatedAt(),
                "/api/videos/" + v.getId() + "/stream",
                v.getOwner() != null ? v.getOwner().getId() : null
        );
    }

    public User findOwner(String username){
        return username == null ? null : userRepository.findByUsername(username).orElse(null);
    }
}
