package com.technova.tagstudio.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatResponseDTO {
    private String reply;
    private String error;
    private String intent;
    private List<String> sources;
    private Long conversationId;
    private Long messageId;

    public ChatResponseDTO() {}

    public ChatResponseDTO(String reply) {
        this.reply = reply;
    }

    public ChatResponseDTO(String reply, String intent, List<String> sources) {
        this.reply = reply;
        this.intent = intent;
        this.sources = (sources != null && !sources.isEmpty()) ? sources : null;
    }

    public ChatResponseDTO(String reply, String intent, List<String> sources, Long conversationId, Long messageId) {
        this(reply, intent, sources);
        this.conversationId = conversationId;
        this.messageId = messageId;
    }

    public static ChatResponseDTO error(String errorMessage) {
        ChatResponseDTO dto = new ChatResponseDTO();
        dto.setError(errorMessage);
        return dto;
    }

    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }

    public String getError() { return error; }
    public void setError(String error) { this.error = error; }

    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }

    public List<String> getSources() { return sources; }
    public void setSources(List<String> sources) { this.sources = sources; }

    public Long getConversationId() { return conversationId; }
    public void setConversationId(Long conversationId) { this.conversationId = conversationId; }

    public Long getMessageId() { return messageId; }
    public void setMessageId(Long messageId) { this.messageId = messageId; }
}
