package com.rentease.ai;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.rentease.http.ApiException;
import com.rentease.http.Json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google Gemini through its REST API (generateContent). Needs GEMINI_API_KEY, ideally a
 * free-tier key from a Google AI Studio project with no billing account linked.
 */
public class GeminiProvider implements AiProvider {
    private static final Logger log = LoggerFactory.getLogger(GeminiProvider.class);
    private static final String API = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final String key;
    private final String model;
    private final JsonMapper mapper;
    private final HttpClient http;

    public GeminiProvider(String key, String model, JsonMapper mapper) {
        this.key = key;
        this.model = model;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String ask(String system, List<Message> messages) {
        List<Object> contents = new ArrayList<>();
        for (Message m : messages) {
            contents.add(Json.obj("role", "assistant".equals(m.role()) ? "model" : "user",
                "parts", List.of(Json.obj("text", m.content()))));
        }
        Map<String, Object> body = Json.obj(
            "systemInstruction", Json.obj("parts", List.of(Json.obj("text", system))),
            "contents", contents,
            "generationConfig", Json.obj("maxOutputTokens", 1000));
        String text = replyText(send(body)).strip();
        return text.isEmpty() ? "Sorry, I can't help with that. Try asking about a RentEase page or feature." : text;
    }

    @Override
    public JsonNode extract(String prompt, Map<String, Object> schema, AiFile file) {
        Object filePart = file.isText()
            ? Json.obj("text", "--- FILE CONTENTS ---\n" + file.text() + "\n--- END OF FILE ---")
            : Json.obj("inlineData", Json.obj("mimeType", file.mimeType(),
                "data", Base64.getEncoder().encodeToString(file.bytes())));
        Map<String, Object> body = Json.obj(
            "contents", List.of(Json.obj("role", "user", "parts", List.of(filePart, Json.obj("text", prompt)))),
            "generationConfig", Json.obj("responseMimeType", "application/json", "responseJsonSchema", schema,
                "maxOutputTokens", 8000));
        String text = replyText(send(body));
        try {
            JsonNode node = mapper.readTree(text);
            if (node == null || !node.isObject()) throw new IllegalArgumentException("not an object");
            return node;
        } catch (RuntimeException e) {
            throw ApiException.message(422, "The assistant couldn't read that file. Try a clearer image or a different file.");
        }
    }

    private JsonNode send(Map<String, Object> body) {
        String url = API + URLEncoder.encode(model, StandardCharsets.UTF_8) + ":generateContent";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", key)
            .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body)))
            .build();
        HttpResponse<byte[]> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("Gemini request failed: {}", e.toString());
            throw unavailable();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
        if (response.statusCode() == 429) {
            log.warn("Gemini rate limit reached");
            throw ApiException.message(429, "The assistant has reached its free daily limit. Please try again later.");
        }
        if (response.statusCode() / 100 != 2) {
            String detail = new String(response.body(), StandardCharsets.UTF_8).replaceAll("\\s+", " ");
            log.warn("Gemini error {}: {}", response.statusCode(), detail.substring(0, Math.min(300, detail.length())));
            throw unavailable();
        }
        try {
            return mapper.readTree(response.body());
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    /** The text of the first answer, all its parts joined. */
    private static String replyText(JsonNode response) {
        StringBuilder text = new StringBuilder();
        for (JsonNode part : response.path("candidates").path(0).path("content").path("parts")) {
            if (part.path("thought").asBoolean(false)) continue;
            text.append(part.path("text").asString(""));
        }
        return text.toString();
    }

    private static ApiException unavailable() {
        return ApiException.message(503, "The assistant is unavailable right now. Please try again later.");
    }
}
