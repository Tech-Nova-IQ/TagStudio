package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.StudioAiFeedback;
import com.technova.tagstudio.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public interface StudioAiFeedbackRepository extends JpaRepository<StudioAiFeedback, Long> {
    Optional<StudioAiFeedback> findByMessageIdAndUserId(Long messageId, Long userId);

    @Transactional
    void deleteByMessageConversationId(Long conversationId);

    @Transactional
    void deleteByUser(User user);
}
