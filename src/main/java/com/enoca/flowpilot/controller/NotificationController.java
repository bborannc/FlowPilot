package com.enoca.flowpilot.controller;

import com.enoca.flowpilot.security.CurrentUserService;
import com.enoca.flowpilot.service.NotificationService;
import com.enoca.flowpilot.service.NotificationStream;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/notifications")
@SecurityRequirement(name = "bearer-key")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService notifications;
    private final NotificationStream stream;
    private final CurrentUserService currentUser;

    @GetMapping
    public NotificationService.Inbox inbox(@RequestParam(required = false) Long before) {
        return notifications.inbox(before == null ? Long.MAX_VALUE : before);
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable Long id) {
        notifications.markRead(id);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead() {
        notifications.markAllRead();
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Jwt jwt) {
        return stream.connect(currentUser.getCurrentEmployeeId(), jwt.getExpiresAt());
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void disconnected() {
        // Kapanan SSE bağlantısına JSON hata yanıtı yazılamaz.
    }
}
