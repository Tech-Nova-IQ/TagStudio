package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.StudioAiAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StudioAiAuditLogRepository extends JpaRepository<StudioAiAuditLog, Long> {
    List<StudioAiAuditLog> findTop50ByOrderByCreatedAtDesc();
    List<StudioAiAuditLog> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
}
