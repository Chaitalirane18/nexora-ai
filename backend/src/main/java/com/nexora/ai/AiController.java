package com.nexora.ai;

import com.nexora.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/ai")
@PreAuthorize("hasAuthority('AI_USE')")
@RequiredArgsConstructor
public class AiController {
    private final ChatService chat;

    record Ask(@NotBlank @Size(max = 4000) String content) {}

    @GetMapping("/status")
    ApiResponse<Map<String, Object>> status() { return ApiResponse.ok(chat.status()); }

    @GetMapping("/conversations")
    ApiResponse<List<Map<String, Object>>> list() { return ApiResponse.ok(chat.conversations()); }

    @PostMapping("/conversations") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<UUID> create() { return ApiResponse.ok(chat.create()); }

    @GetMapping("/conversations/{id}/messages")
    ApiResponse<List<Map<String, Object>>> messages(@PathVariable UUID id) { return ApiResponse.ok(chat.messages(id)); }

    @DeleteMapping("/conversations/{id}")
    ApiResponse<Void> delete(@PathVariable UUID id) { chat.delete(id); return ApiResponse.ok(null); }

    @PostMapping(value = "/conversations/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter ask(@PathVariable UUID id, @Valid @RequestBody Ask r) { return chat.ask(id, r.content()); }
}
