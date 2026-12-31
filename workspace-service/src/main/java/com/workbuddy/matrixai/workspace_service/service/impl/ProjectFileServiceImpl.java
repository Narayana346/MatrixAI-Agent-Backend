package com.workbuddy.matrixai.workspace_service.service.impl;

import com.workbuddy.matrixai.common_lib.dto.FileNode;
import com.workbuddy.matrixai.common_lib.dto.FileTreeDto;
import com.workbuddy.matrixai.common_lib.error.ResourceNotFoundException;
import com.workbuddy.matrixai.workspace_service.dto.project.FileContentResponse;
import com.workbuddy.matrixai.workspace_service.entity.Project;
import com.workbuddy.matrixai.workspace_service.entity.ProjectFile;
import com.workbuddy.matrixai.workspace_service.mapper.ProjectFileMapper;
import com.workbuddy.matrixai.workspace_service.repository.ProjectFileRepository;
import com.workbuddy.matrixai.workspace_service.repository.ProjectRepository;
import com.workbuddy.matrixai.workspace_service.service.ProjectFileService;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.RemoveObjectsArgs;
import io.minio.Result;
import io.minio.messages.DeleteError;
import io.minio.messages.DeleteObject;
import io.minio.messages.Item;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProjectFileServiceImpl implements ProjectFileService {

    private final ProjectRepository projectRepository;
    private final ProjectFileRepository projectFileRepository;
    private final MinioClient minioClient;
    private final ProjectFileMapper projectFileMapper;

    @Value("${minio.project-bucket}")
    private String projectBucket;

    private static final String BUCKET_NAME = "projects";


    @Override
    public FileTreeDto getFileTree(Long projectId) {
        List<ProjectFile> projectFileList = projectFileRepository.findByProjectId(projectId);
        List<FileNode> projectFileNodes = projectFileMapper.toListOfFileNode(projectFileList);
        return new FileTreeDto(projectFileNodes);
    }

    @Override
    public String getFileContent(Long projectId, String path) {
        String objectName = projectId + "/" + path;
        try (
                InputStream is = minioClient.getObject(
                        GetObjectArgs.builder()
                                .bucket(BUCKET_NAME)
                                .object(objectName)
                                .build())) {

            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Failed to read file: {}/{}", projectId, path, e);
            throw new RuntimeException("Failed to read file content", e);
        }
    }

    @Override
    @Transactional
    @PreAuthorize("@security.canEditProject(#projectId)")
    public void saveFile(Long projectId, String path, String content) {
        Project project = projectRepository.findById(projectId).orElseThrow(
                () -> new ResourceNotFoundException("Project", projectId.toString())
        );

        String cleanPath = path.startsWith("/") ? path.substring(1) : path;
        String objectKey = projectId + "/" + cleanPath;

        try {
            byte[] contentBytes = content.getBytes(StandardCharsets.UTF_8);
            InputStream inputStream = new ByteArrayInputStream(contentBytes);
            // saving the file content
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(projectBucket)
                            .object(objectKey)
                            .stream(inputStream, contentBytes.length, -1)
                            .contentType(determineContentType(path))
                            .build());

            // Saving the metaData
            ProjectFile file = projectFileRepository.findByProjectIdAndPath(projectId, cleanPath)
                    .orElseGet(() -> ProjectFile.builder()
                            .project(project)
                            .path(cleanPath)
                            .minioObjectKey(objectKey) // Use the key we generated
                            .createdAt(Instant.now())
                            .build());

            file.setUpdatedAt(Instant.now());
            projectFileRepository.save(file);
            log.info("Saved file: {}", objectKey);
        } catch (Exception e) {
            log.error("Failed to save file {}/{}", projectId, cleanPath, e);
            throw new RuntimeException("File save failed", e);
        }

    }

    @Override
    @Transactional
    @PreAuthorize("@security.canEditProject(#projectId)")
    public void deleteFile(Long projectId, String path) {
        String cleanPath = path.startsWith("/") ? path.substring(1) : path;
        String objectKey = projectId + "/" + cleanPath;

        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(projectBucket)
                            .object(objectKey)
                            .build());

            projectFileRepository.deleteByProjectIdAndPath(projectId, cleanPath);
            log.info("Deleted file: {}", objectKey);
        } catch (Exception e) {
            log.error("Failed to delete file {}/{}", projectId, cleanPath, e);
            throw new RuntimeException("File delete failed", e);
        }
    }

    @Override
    @Transactional
    public void deleteProjectFiles(Long projectId) {
        String prefix = projectId + "/";

        try {
            Iterable<Result<Item>> listing = minioClient.listObjects(
                    ListObjectsArgs.builder()
                            .bucket(projectBucket)
                            .prefix(prefix)
                            .recursive(true)
                            .build());

            List<DeleteObject> objectsToDelete = new ArrayList<>();
            for (Result<Item> result : listing) {
                objectsToDelete.add(new DeleteObject(result.get().objectName()));
            }

            if (!objectsToDelete.isEmpty()) {
                Iterable<Result<DeleteError>> deleteResults = minioClient.removeObjects(
                        RemoveObjectsArgs.builder()
                                .bucket(projectBucket)
                                .objects(objectsToDelete)
                                .build());

                for (Result<DeleteError> deleteResult : deleteResults) {
                    DeleteError error = deleteResult.get();
                    log.error("Failed to delete object {} from bucket {}: {}",
                            error.objectName(), projectBucket, error.message());
                }
            }

            projectFileRepository.deleteByProjectId(projectId);
            log.info("Deleted {} MinIO object(s) for project {}", objectsToDelete.size(), projectId);
        } catch (Exception e) {
            log.error("Failed to delete files for project {}", projectId, e);
            throw new RuntimeException("Failed to delete project files", e);
        }
    }

    private String determineContentType(String path) {
        String type = URLConnection.guessContentTypeFromName(path);
        if (type != null) return type;
        if (path.endsWith(".jsx") || path.endsWith(".ts") || path.endsWith(".tsx")) return "text/javascript";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".css")) return "text/css";

        return "text/plain";
    }
}
