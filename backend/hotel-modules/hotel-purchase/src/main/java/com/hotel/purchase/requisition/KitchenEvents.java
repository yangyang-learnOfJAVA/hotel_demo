package com.hotel.purchase.requisition;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Only signal changes. The regular board endpoint applies the current user's data scope. */
@RestController
public class KitchenEvents {
    public record Changed() {}
    private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean pendingChange = new AtomicBoolean();

    @GetMapping(value = "/api/purchase/requisitions/events", produces = "text/event-stream")
    public SseEmitter subscribe() throws IOException {
        SseEmitter emitter = new SseEmitter(300_000L);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> {
            clients.remove(emitter);
            emitter.complete();
        });
        emitter.onError(error -> clients.remove(emitter));
        emitter.send(SseEmitter.event().data("ready"));
        clients.add(emitter);
        return emitter;
    }

    // A disconnected stream has no response body left for the global JSON handler.
    @org.springframework.web.bind.annotation.ExceptionHandler(IOException.class)
    public void disconnected(IOException ignored) {}

    @TransactionalEventListener
    public void changed(Changed event) {
        pendingChange.set(true);
    }

    @Scheduled(fixedDelay = 250)
    public void flushChanges() {
        if (pendingChange.getAndSet(false)) {
            broadcast(true);
        }
    }

    @Scheduled(fixedDelay = 20000)
    public void heartbeat() {
        broadcast(false);
    }

    private void broadcast(boolean changed) {
        for (SseEmitter client : clients) {
            try {
                client.send(changed ? SseEmitter.event().data("changed") : SseEmitter.event().comment("keepalive"));
            } catch (IOException | IllegalStateException closed) {
                clients.remove(client);
            }
        }
    }
}
