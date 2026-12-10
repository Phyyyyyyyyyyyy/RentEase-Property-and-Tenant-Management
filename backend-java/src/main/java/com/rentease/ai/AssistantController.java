package com.rentease.ai;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;

/**
 * AI features API. HTTP only; the rules are in AssistantService.
 *
 *   GET  /api/assistant/                    {enabled}: whether the AI features are on
 *   POST /api/assistant/                    help chat (any signed-in user)
 *   POST /api/assistant/property-draft/     owner: a listing file into a property draft
 *   POST /api/assistant/receipt/{id}/       owner/manager: a receipt into the record-payment form
 */
@RestController
public class AssistantController {
    private final AssistantService assistant;

    public AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    @Endpoint
    @GetMapping("/api/assistant/")
    public Map<String, Object> status() {
        return Map.of("enabled", assistant.enabled());
    }

    @Endpoint
    @PostMapping("/api/assistant/")
    public Map<String, Object> chat(@CurrentUser User user, RequestData body) {
        return Map.of("reply", assistant.chat(user, body.get("messages")));
    }

    @Endpoint(roles = "owner", uploads = true)
    @PostMapping("/api/assistant/property-draft/")
    public Map<String, Object> propertyDraft(@CurrentUser User user, RequestData body) {
        return assistant.propertyDraft(user, body.form().file("file"));
    }

    @Endpoint(roles = {"owner", "manager"}, uploads = true)
    @PostMapping("/api/assistant/receipt/{id}/")
    public Map<String, Object> receipt(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return assistant.receipt(user, Ids.parse(id), body.form().file("proof"));
    }
}
