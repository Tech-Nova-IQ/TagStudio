package com.technova.tagstudio.service;

import com.technova.tagstudio.model.StudioAiIntent;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Classifies incoming Studio AI user prompts into actionable creator/SEO intents.
 */
@Service
public class IntentClassifierService {

    private static final Pattern STANDALONE_SHORTS = Pattern.compile("\\bshorts\\b");

    public StudioAiIntent classify(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return StudioAiIntent.GENERAL_CONVERSATION;
        }
        String q = userMessage.toLowerCase(Locale.ROOT).trim();

        // Casual greetings / short pleasantries
        if (q.matches("^(hi|hello|hey|good\\s+(morning|afternoon|evening)|how\\s+are\\s+you|thanks|thank\\s+you)[!?.\\s]*$")) {
            return StudioAiIntent.GENERAL_CONVERSATION;
        }

        // Content calendar / scheduling
        if (containsAny(q, "content calendar", "upload schedule", "posting schedule", "weekly plan",
                "monthly plan", "30-day plan", "30 day plan", "content plan")) {
            return StudioAiIntent.CONTENT_CALENDAR_PLANNING;
        }

        // Shorts optimization
        if (STANDALONE_SHORTS.matcher(q).find()
                || containsAny(q, "youtube short", "short video", "swiped away",
                        "vertical video", "60 second", "loopable")) {
            return StudioAiIntent.SHORTS_OPTIMIZATION;
        }

        // Explicit metadata generation (integrates with frozen TagGeneratorService)
        if (containsAny(q, "generate title", "write a title", "suggest title", "title options", "title ideas",
                "generate description", "write a description", "write description", "video description",
                "generate hashtag", "recommend hashtag", "suggest hashtag", "hashtags for",
                "generate tag", "suggest tag", "tags for", "keywords for", "playlist metadata",
                "playlist description", "call to action", "write cta", "generate metadata", "metadata for")) {
            return StudioAiIntent.METADATA_GENERATION;
        }

        // Video ideas, hooks, content structure
        if (containsAny(q, "video idea", "video ideas", "hook", "hooks", "script structure",
                "video structure", "intro script", "improve my video", "content structure", "outline for")) {
            return StudioAiIntent.VIDEO_IDEAS_AND_HOOKS;
        }

        // Keyword research & topic/competitor analysis
        if (containsAny(q, "keyword research", "search intent", "analyze topic", "analyse topic",
                "topic analysis", "competitor", "niche research", "long-tail", "long tail", "search volume")) {
            return StudioAiIntent.KEYWORD_TOPIC_ANALYSIS;
        }

        // Channel growth, retention, analytics
        if (containsAny(q, "grow my channel", "channel growth", "get more views", "more subscribers",
                "audience retention", "watch time", "ctr", "click-through", "click through",
                "youtube analytics", "returning viewers", "impressions", "engagement strateg")) {
            return StudioAiIntent.CHANNEL_GROWTH_STRATEGY;
        }

        // General YouTube SEO education / explanation
        if (containsAny(q, "youtube seo", "seo", "algorithm", "search and discovery", "hashtag",
                "youtube tag", "ranking", "discoverability", "thumbnail", "chapters", "timestamps",
                "youtube", "creator", "playlist")) {
            return StudioAiIntent.SEO_EXPERT_EXPLANATION;
        }

        return StudioAiIntent.GENERAL_CONVERSATION;
    }

    public boolean shouldUseRag(StudioAiIntent intent) {
        return intent != null && intent != StudioAiIntent.GENERAL_CONVERSATION;
    }

    public boolean shouldIntegrateTagGenerator(StudioAiIntent intent, String message) {
        if (intent == StudioAiIntent.METADATA_GENERATION || intent == StudioAiIntent.KEYWORD_TOPIC_ANALYSIS) {
            return true;
        }
        if (intent == StudioAiIntent.SHORTS_OPTIMIZATION && message != null) {
            String lower = message.toLowerCase(Locale.ROOT);
            return containsAny(lower, "generate", "write", "suggest", "title", "description", "hashtag", "tag");
        }
        return false;
    }

    private boolean containsAny(String text, String... phrases) {
        for (String p : phrases) {
            if (text.contains(p)) {
                return true;
            }
        }
        return false;
    }
}
