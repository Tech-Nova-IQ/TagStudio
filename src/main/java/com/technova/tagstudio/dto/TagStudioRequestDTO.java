package com.technova.tagstudio.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

public class TagStudioRequestDTO {
    @Size(max = 120, message = "Channel name cannot exceed 120 characters")
    private String channelName;

    @Size(max = 300, message = "Video topic cannot exceed 300 characters")
    private String videoTopic;

    @Size(max = 20, message = "Cannot select more than 20 categories")
    private List<String> selectedCategories;

    @Size(max = 4000, message = "Prompt cannot exceed 4000 characters")
    private String prompt;

    public TagStudioRequestDTO() {}

    public TagStudioRequestDTO(String channelName, String videoTopic, List<String> selectedCategories) {
        this.channelName = channelName;
        this.videoTopic = videoTopic;
        this.selectedCategories = selectedCategories;
    }

    public TagStudioRequestDTO(String channelName, String videoTopic, List<String> selectedCategories, String prompt) {
        this.channelName = channelName;
        this.videoTopic = videoTopic;
        this.selectedCategories = selectedCategories;
        this.prompt = prompt;
    }

    public String getChannelName() {
        return channelName;
    }

    public void setChannelName(String channelName) {
        this.channelName = channelName;
    }

    public String getVideoTopic() {
        return videoTopic;
    }

    public void setVideoTopic(String videoTopic) {
        this.videoTopic = videoTopic;
    }

    public List<String> getSelectedCategories() {
        return selectedCategories;
    }

    public void setSelectedCategories(List<String> selectedCategories) {
        this.selectedCategories = selectedCategories;
    }

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }
}
