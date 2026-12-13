package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.StudioAiConversation;
import com.technova.tagstudio.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface StudioAiConversationRepository extends JpaRepository<StudioAiConversation, Long> {
    List<StudioAiConversation> findByUserId(Long userId);
    List<StudioAiConversation> findByUserIdAndActiveTrueOrderByUpdatedAtDesc(Long userId);
    Optional<StudioAiConversation> findByIdAndUserId(Long id, Long userId);
    @Transactional
    void deleteByUser(User user);
}
