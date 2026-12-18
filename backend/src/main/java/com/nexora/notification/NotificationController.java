package com.nexora.notification;

import com.nexora.common.ApiResponse;
import com.nexora.common.PageResponse;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService service;

    @GetMapping
    ApiResponse<PageResponse<Map<String, Object>>> list(@RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(unread, page, size));
    }

    @GetMapping("/unread-count")
    ApiResponse<Long> count() { return ApiResponse.ok(service.unreadCount()); }

    @PutMapping("/{id}")
    ApiResponse<Void> mark(@PathVariable UUID id, @RequestParam boolean read) { service.markRead(id, read); return ApiResponse.ok(null); }

    @PostMapping("/read-all")
    ApiResponse<Void> all() { service.markAllRead(); return ApiResponse.ok(null); }
}
