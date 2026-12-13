package com.technova.tagstudio.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Generates normalized dense vector embeddings using Google Gemini's OpenAI-compatible Embeddings API.
 * Reuses GEMINI_API_KEY without exposing keys in logs and falls back gracefully if offline/unconfigured.
 */
@Service
public class GeminiEmbeddingService {

    private static final Logger logger = LoggerFactory.getLogger(GeminiEmbeddingService.class);

    @Value("${gemini.api.key:}")
    private String configuredApiKey;

    @Value("${gemini.embedding.model:gemini-embedding-001}")
    private String embeddingModel;

    @Value("${gemini.embedding.url:https://generativelanguage.googleapis.com/v1beta/openai/embeddings}")
    private String embeddingUrl;

    @Value("${app.studio-ai.rag.embeddings-enabled:true}")
    private boolean embeddingsEnabled;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public GeminiEmbeddingService(ObjectMapper objectMapper) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), objectMapper);
    }

    public GeminiEmbeddingService(HttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public boolean isAvailable() {
        if (!embeddingsEnabled) {
            return false;
        }
        String apiKey = resolveApiKey();
        return apiKey != null && !apiKey.isBlank();
    }

    public Optional<float[]> embed(String text) {
        if (!embeddingsEnabled || text == null || text.isBlank()) {
            return Optional.empty();
        }
        String apiKey = resolveApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", embeddingModel);
            payload.put("input", text.length() > 6000 ? text.substring(0, 6000) : text);

            String requestJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(embeddingUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                logger.warn("[RAG_EMBED] Embedding API returned HTTP {} for model '{}'", response.statusCode(), embeddingModel);
                return Optional.empty();
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode vectorNode = root.path("data").path(0).path("embedding");
            if (!vectorNode.isArray() || vectorNode.isEmpty()) {
                logger.warn("[RAG_EMBED] Embedding response contained no vector array");
                return Optional.empty();
            }

            float[] vec = new float[vectorNode.size()];
            double normSq = 0.0;
            for (int i = 0; i < vectorNode.size(); i++) {
                float v = (float) vectorNode.get(i).asDouble();
                vec[i] = v;
                normSq += (double) v * v;
            }
            if (normSq > 0.0) {
                float norm = (float) Math.sqrt(normSq);
                for (int i = 0; i < vec.length; i++) {
                    vec[i] = vec[i] / norm;
                }
            }
            return Optional.of(vec);
        } catch (Exception e) {
            logger.warn("[RAG_EMBED] Embedding generation failed; falling back to lexical retrieval ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    public String serializeVector(float[] vector) {
        if (vector == null || vector.length == 0) return null;
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (Exception e) {
            return null;
        }
    }

    public float[] deserializeVector(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception e) {
            return null;
        }
    }

    public static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) return 0.0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private String resolveApiKey() {
        if (configuredApiKey != null && !configuredApiKey.isBlank()) {
            return configuredApiKey.trim();
        }
        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        return null;
    }
}
