package com.technova.tagstudio.dto;

import com.technova.tagstudio.model.StudioAiConversation;
import com.technova.tagstudio.model.StudioAiFeedback;
import com.technova.tagstudio.model.StudioAiMessage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public class StudioAiConversationDTO {

    public record ConversationSummary(
            Long id,
            String title,
            String topic,
            String channelName,
            long messageCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        public static ConversationSummary from(StudioAiConversation c, long messageCount) {
            return new ConversationSummary(
                    c.getId(),
                    c.getTitle(),
                    c.getTopic(),
                    c.getChannelName(),
                    messageCount,
                    c.getCreatedAt(),
                    c.getUpdatedAt()
            );
        }
    }

    public record MessageView(
            Long id,
            Long conversationId,
            String role,
            String content,
            String intent,
            String modelUsed,
            String ragSourcesJson,
            String ragRetrievalMode,
            int ragChunkCount,
            Long latencyMs,
            LocalDateTime createdAt
    ) {
        public static MessageView from(StudioAiMessage m) {
            return new MessageView(
                    m.getId(),
                    m.getConversation().getId(),
                    m.getRole(),
                    m.getContent(),
                    m.getIntent(),
                    m.getModelUsed(),
                    m.getRagSourcesJson(),
                    m.getRagRetrievalMode(),
                    m.getRagChunkCount(),
                    m.getLatencyMs(),
                    m.getCreatedAt()
            );
        }
    }

    public record FeedbackRequest(
            @Min(value = -1, message = "Rating must be between -1 and 5")
            @Max(value = 5, message = "Rating must be between -1 and 5")
            int rating,

            @Size(max = 1000, message = "Feedback comment cannot exceed 1000 characters")
            String comment
    ) {}

    public record FeedbackView(
            Long id,
            Long messageId,
            int rating,
            String comment,
            LocalDateTime updatedAt
    ) {
        public static FeedbackView from(StudioAiFeedback f) {
            return new FeedbackView(
                    f.getId(),
                    f.getMessage().getId(),
                    f.getRating(),
                    f.getComment(),
                    f.getUpdatedAt()
            );
        }
    }
}
