package com.toolcnc.api.security;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SseService {

    private final Map<String, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter createEmitter(String username) {
        // Timeout set to a large value or Long.MAX_VALUE to avoid frequent reconnections
        SseEmitter emitter = new SseEmitter(24 * 60 * 60 * 1000L); // 24 hours
        
        // Remove emitter on completion, timeout, or error
        emitter.onCompletion(() -> removeEmitter(username, emitter));
        emitter.onTimeout(() -> removeEmitter(username, emitter));
        emitter.onError((e) -> removeEmitter(username, emitter));
        
        emitters.compute(username, (key, userEmitters) -> {
            if (userEmitters == null) {
                userEmitters = ConcurrentHashMap.newKeySet();
            }
            userEmitters.add(emitter);
            return userEmitters;
        });
        
        // Send a dummy event to establish the connection
        try {
            emitter.send(SseEmitter.event().name("connected").data("SSE connection established"));
        } catch (IOException e) {
            removeEmitter(username, emitter);
        }
        
        return emitter;
    }

    public void sendLogoutEvent(String username) {
        Set<SseEmitter> userEmitters = emitters.get(username);
        if (userEmitters != null) {
            for (SseEmitter emitter : userEmitters) {
                removeEmitter(username, emitter);
                try {
                    emitter.send(SseEmitter.event().name("logout").data("{\"action\": \"LOGOUT\"}"));
                    emitter.complete();
                } catch (IOException e) {
                    emitter.completeWithError(e);
                }
            }
        }
    }

    private void removeEmitter(String username, SseEmitter emitter) {
        emitters.computeIfPresent(username, (key, userEmitters) -> {
            userEmitters.remove(emitter);
            return userEmitters.isEmpty() ? null : userEmitters;
        });
    }
}
