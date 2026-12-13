package com.technova.tagstudio.repository;

import com.technova.tagstudio.model.StudioAiMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface StudioAiMessageRepository extends JpaRepository<StudioAiMessage, Long> {
    List<StudioAiMessage> findByConversationIdOrderByCreatedAtAsc(Long conversationId);

    @Query("SELECT m FROM StudioAiMessage m JOIN FETCH m.conversation c WHERE m.id = :messageId AND c.user.id = :userId")
    Optional<StudioAiMessage> findByIdAndOwnerUserId(@Param("messageId") Long messageId, @Param("userId") Long userId);

    long countByConversationId(Long conversationId);

    @Query("SELECT m.conversation.id, COUNT(m) FROM StudioAiMessage m WHERE m.conversation.id IN :conversationIds GROUP BY m.conversation.id")
    List<Object[]> countByConversationIds(@Param("conversationIds") List<Long> conversationIds);

    @Transactional
    void deleteByConversationId(Long conversationId);
}
