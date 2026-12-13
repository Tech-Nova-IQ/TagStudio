package com.technova.tagstudio.service;

import com.technova.tagstudio.dto.CategoryDataDTO;
import com.technova.tagstudio.dto.TagStudioRequestDTO;
import com.technova.tagstudio.dto.TagStudioResponseDTO;
import com.technova.tagstudio.dto.YoutubeActivityDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Integrates Studio AI with existing TechNova Tag Studio services (TagGeneratorService and YoutubeActivityService)
 * strictly read-only, avoiding duplicate metadata generators and never modifying TagGeneratorService.
 */
@Service
public class CreatorAssistantService {

    private static final Logger logger = LoggerFactory.getLogger(CreatorAssistantService.class);

    private final TagGeneratorService tagGeneratorService;
    private final YoutubeActivityService youtubeActivityService;

    public CreatorAssistantService(TagGeneratorService tagGeneratorService,
                                   YoutubeActivityService youtubeActivityService) {
        this.tagGeneratorService = tagGeneratorService;
        this.youtubeActivityService = youtubeActivityService;
    }

    /**
     * Builds compact, factual backend metadata & topic activity context for Studio AI prompt grounding
     * by delegating read-only to existing TechNova Tag Studio services.
     */
    public String buildWorkspaceContext(String topic, String channel, List<String> selectedCategories) {
        if (topic == null || topic.isBlank()) {
            return "";
        }

        StringBuilder ctx = new StringBuilder();
        try {
            TagStudioRequestDTO req = new TagStudioRequestDTO(
                    (channel != null && !channel.isBlank()) ? channel : "TechNova IQ",
                    topic,
                    (selectedCategories != null && !selectedCategories.isEmpty())
                            ? selectedCategories
                            : List.of("topic", "core", "seo")
            );
            TagStudioResponseDTO studioData = tagGeneratorService.generateStudioData(req);

            ctx.append("Existing TechNova Tag Studio engine context for topic '")
                    .append(studioData.getVideoTopic()).append("':\n");

            if (studioData.getMetadata() != null && studioData.getMetadata().getTitleOptions() != null) {
                List<String> sampleTitles = studioData.getMetadata().getTitleOptions().stream()
                        .limit(3)
                        .collect(Collectors.toList());
                if (!sampleTitles.isEmpty()) {
                    ctx.append("- Sample engine titles: ").append(String.join(" | ", sampleTitles)).append("\n");
                }
            }

            if (studioData.getCategories() != null && !studioData.getCategories().isEmpty()) {
                CategoryDataDTO firstCat = studioData.getCategories().get(0);
                if (firstCat.getHashtags() != null && !firstCat.getHashtags().isEmpty()) {
                    String tags = firstCat.getHashtags().stream().limit(6).collect(Collectors.joining(" "));
                    ctx.append("- Sample engine hashtags: ").append(tags).append("\n");
                }
                if (firstCat.getKeywords() != null && !firstCat.getKeywords().isEmpty()) {
                    String kws = firstCat.getKeywords().stream().limit(6).collect(Collectors.joining(", "));
                    ctx.append("- Sample engine keywords: ").append(kws).append("\n");
                }
            }

            if (studioData.getPlaylistMetadata() != null && studioData.getPlaylistMetadata().getPlaylistNames() != null
                    && !studioData.getPlaylistMetadata().getPlaylistNames().isEmpty()) {
                ctx.append("- Suggested playlist angle: ")
                        .append(studioData.getPlaylistMetadata().getPlaylistNames().get(0)).append("\n");
            }
        } catch (Exception e) {
            logger.warn("[CREATOR_ASSISTANT] TagGeneratorService context lookup skipped: {}", e.getMessage());
        }

        try {
            YoutubeActivityDTO activity = youtubeActivityService.getActivityForQuery(topic);
            if (activity != null && "active".equalsIgnoreCase(activity.getStatus())) {
                ctx.append("- Estimated topic activity signal (heuristic): ")
                        .append(activity.getStatus())
                        .append(" (simulated avg views ~").append(activity.getAvgViews()).append(")\n");
            }
        } catch (Exception e) {
            logger.warn("[CREATOR_ASSISTANT] YoutubeActivityService lookup skipped: {}", e.getMessage());
        }

        return ctx.toString().trim();
    }
}
