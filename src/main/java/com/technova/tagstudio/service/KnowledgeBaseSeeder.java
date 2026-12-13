package com.technova.tagstudio.service;

import com.technova.tagstudio.model.KnowledgeSourceType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Idempotently seeds the curated YouTube SEO reference corpus into the Knowledge Base on startup.
 * Skips documents whose content hash is unchanged so restarts are fast and do not burn embedding quota.
 */
@Component
public class KnowledgeBaseSeeder implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(KnowledgeBaseSeeder.class);

    private record SeedDoc(String slug, String title, String category, KnowledgeSourceType sourceType, String sourceUrl, String classpathFile) {}

    private static final List<SeedDoc> CURATED_DOCS = List.of(
            new SeedDoc("youtube-seo-and-discovery",
                    "YouTube SEO Fundamentals & Search and Discovery",
                    "seo-fundamentals",
                    KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE,
                    "https://support.google.com/youtube/answer/141805",
                    "knowledge/01-youtube-seo-and-discovery.md"),
            new SeedDoc("keyword-research-and-search-intent",
                    "Keyword Research, Search Intent & Competitor/Niche Research",
                    "keyword-research",
                    KnowledgeSourceType.SEO_BEST_PRACTICE,
                    null,
                    "knowledge/02-keyword-research-and-search-intent.md"),
            new SeedDoc("titles-descriptions-and-metadata",
                    "YouTube Title & Description Optimization Guidelines",
                    "metadata-optimization",
                    KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE,
                    "https://support.google.com/youtube/answer/12340300",
                    "knowledge/03-titles-descriptions-and-metadata.md"),
            new SeedDoc("hashtags-and-tags-strategy",
                    "YouTube Hashtag Strategies & Video Tags Relevance",
                    "hashtags-tags",
                    KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE,
                    "https://support.google.com/youtube/answer/6390658",
                    "knowledge/04-hashtags-and-tags-strategy.md"),
            new SeedDoc("youtube-shorts-seo",
                    "YouTube Shorts SEO & Optimization",
                    "shorts-seo",
                    KnowledgeSourceType.SEO_BEST_PRACTICE,
                    null,
                    "knowledge/05-youtube-shorts-seo.md"),
            new SeedDoc("retention-engagement-and-analytics",
                    "Audience Retention, Engagement & YouTube Analytics Concepts",
                    "analytics-retention",
                    KnowledgeSourceType.OFFICIAL_YOUTUBE_GUIDANCE,
                    "https://support.google.com/youtube/answer/9314415",
                    "knowledge/06-retention-engagement-and-analytics.md"),
            new SeedDoc("content-planning-and-channel-growth",
                    "Content Planning, Video Structure & Channel Growth Strategies",
                    "channel-growth",
                    KnowledgeSourceType.SEO_BEST_PRACTICE,
                    null,
                    "knowledge/07-content-planning-and-channel-growth.md")
    );

    private final KnowledgeIngestionService ingestionService;

    @Value("${app.studio-ai.knowledge.seed-on-startup:true}")
    private boolean seedOnStartup;

    public KnowledgeBaseSeeder(KnowledgeIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!seedOnStartup) {
            logger.info("[RAG_SEED] Knowledge base startup seeding disabled.");
            return;
        }
        int seeded = 0;
        for (SeedDoc spec : CURATED_DOCS) {
            try {
                ClassPathResource resource = new ClassPathResource(spec.classpathFile());
                if (!resource.exists()) continue;
                String content = resource.getContentAsString(StandardCharsets.UTF_8);
                ingestionService.seedIfMissing(
                        spec.slug(), spec.title(), spec.category(),
                        spec.sourceType(), spec.sourceUrl(), content);
                seeded++;
            } catch (Exception e) {
                logger.warn("[RAG_SEED] Failed to seed knowledge document '{}': {}", spec.slug(), e.getMessage());
            }
        }
        logger.info("[RAG_SEED] Curated YouTube SEO knowledge base verified ({} documents ready).", seeded);
    }
}
