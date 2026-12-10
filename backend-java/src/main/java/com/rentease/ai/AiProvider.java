package com.rentease.ai;

import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;

/**
 * The AI model behind the assistant (Gemini in production, a fake in tests).
 *
 * Implementations throw {@link com.rentease.http.ApiException} with a message for the user
 * when the service fails (429 when its free limit is used up, 503 otherwise).
 */
public interface AiProvider {

    /** One chat message. role is "user" or "assistant". */
    record Message(String role, String content) {}

    /** The help chat's reply to `messages` (oldest first, ending with the user's question). */
    String ask(String system, List<Message> messages);

    /** An object matching the JSON `schema`, read from `file` following `prompt`. */
    JsonNode extract(String prompt, Map<String, Object> schema, AiFile file);
}
