package com.technova.tagstudio.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

public class ChatRequestDTO {
    @Size(max = 50, message = "Conversation history cannot exceed 50 messages")
    private List<ChatMessageDTO> messages;

    @Size(max = 300, message = "Topic cannot exceed 300 characters")
    private String topic;

    @Size(max = 120, message = "Channel name cannot exceed 120 characters")
    private String channel;

    @Size(max = 20, message = "Cannot select more than 20 categories")
    private List<String> selectedCategories;

    private Long conversationId;

    public ChatRequestDTO() {}

    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }

    public List<ChatMessageDTO> getMessages() {
        return messages;
    }

    public void setMessages(List<ChatMessageDTO> messages) {
        this.messages = messages;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public List<String> getSelectedCategories() {
        return selectedCategories;
    }

    public void setSelectedCategories(List<String> selectedCategories) {
        this.selectedCategories = selectedCategories;
    }
}
