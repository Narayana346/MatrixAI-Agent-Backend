package com.workbuddy.matrixai.workspace_service.repository;

import com.workbuddy.matrixai.workspace_service.entity.ProjectFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectFileRepository extends JpaRepository<ProjectFile, Long> {

    Optional<ProjectFile> findByProjectIdAndPath(Long projectId, String cleanPath);

    List<ProjectFile> findByProjectId(Long projectId);

    void deleteByProjectIdAndPath(Long projectId, String path);

    // Bulk delete instead of a derived find-then-remove: loading these entities into the
    // same persistence context as a pending Project removal (softDelete) makes Hibernate
    // flush a bogus UPDATE ... project_id=NULL before the deletes, which fails the NOT NULL
    // constraint and aborts the whole transaction.
    @Modifying
    @Query("DELETE FROM ProjectFile f WHERE f.project.id = :projectId")
    void deleteByProjectId(@Param("projectId") Long projectId);
}
