package com.enoca.flowpilot.service;

import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
@EnableScheduling
public class NotificationStream {
    private record Client(Long userId, Instant expires, SseEmitter emitter) {}
    private final Set<Client> clients = ConcurrentHashMap.newKeySet();

    public SseEmitter connect(Long userId, Instant expires) {
        var emitter = new SseEmitter(0L);
        var client = new Client(userId, expires, emitter);
        emitter.onCompletion(() -> clients.remove(client));
        emitter.onTimeout(() -> clients.remove(client));
        emitter.onError(error -> clients.remove(client));
        clients.add(client);
        send(client, "ready");
        return emitter;
    }

    @TransactionalEventListener
    public void afterCommit(NotificationService.Changed change) {
        for (Client client : clients) {
            if (client.userId().equals(change.recipientId())) {
                send(client, change.workflow() ? "workflow" : "read");
            }
        }
    }

    @Scheduled(fixedDelay = 20000)
    public void heartbeat() {
        clients.forEach(client -> send(client, "ping"));
    }

    private void send(Client client, String signal) {
        var emitter = client.emitter();
        if (!Instant.now().isBefore(client.expires())) {
            clients.remove(client);
            emitter.complete();
            return;
        }
        try {
            emitter.send(SseEmitter.event().data(signal));
        } catch (IOException | IllegalStateException disconnected) {
            clients.remove(client);
        }
    }
}
