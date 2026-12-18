package com.example.gromedia.repository;

import com.example.gromedia.model.UploadTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UploadTaskRepository extends JpaRepository<UploadTask, String> {
    List<UploadTask> findByStatus(String status);
}
