package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Controla la tasa de intentos fallidos de inicio de sesión mediante ventana deslizante
 * para mitigar ataques de fuerza bruta por IP y por usuario+IP.
 */
@Service
@RequiredArgsConstructor
public class LoginRateLimiterService {

    private final AppProperties appProperties;
    private final Map<String, Deque<Instant>> attemptsByKey = new ConcurrentHashMap<>();

    public boolean isBlocked(String ipAddress, String username) {
        int maxAttempts = appProperties.getSecurity().getLoginMaxAttempts();
        return countRecentAttempts(buildUserIpKey(ipAddress, username)) >= maxAttempts
                || countRecentAttempts(buildIpKey(ipAddress)) >= maxAttempts * 3;
    }

    public void recordFailure(String ipAddress, String username) {
        Instant now = Instant.now();
        recordAttempt(buildUserIpKey(ipAddress, username), now);
        recordAttempt(buildIpKey(ipAddress), now);
    }

    public void resetForSuccess(String ipAddress, String username) {
        attemptsByKey.remove(buildUserIpKey(ipAddress, username));
    }

    public void clearAll() {
        attemptsByKey.clear();
    }

    private int countRecentAttempts(String key) {
        Deque<Instant> queue = attemptsByKey.get(key);
        if (queue == null) {
            return 0;
        }
        Instant cutoff = Instant.now().minusSeconds(appProperties.getSecurity().getLoginWindowMinutes() * 60L);
        synchronized (queue) {
            pruneOld(queue, cutoff);
            return queue.size();
        }
    }

    private void recordAttempt(String key, Instant now) {
        Deque<Instant> queue = attemptsByKey.computeIfAbsent(key, k -> new ArrayDeque<>());
        Instant cutoff = now.minusSeconds(appProperties.getSecurity().getLoginWindowMinutes() * 60L);
        synchronized (queue) {
            pruneOld(queue, cutoff);
            queue.addLast(now);
        }
    }

    private void pruneOld(Deque<Instant> queue, Instant cutoff) {
        while (!queue.isEmpty() && queue.peekFirst().isBefore(cutoff)) {
            queue.removeFirst();
        }
    }

    private String buildUserIpKey(String ipAddress, String username) {
        String ip = ipAddress != null ? ipAddress : "unknown";
        String user = username != null ? username.trim().toLowerCase() : "";
        return "userip:" + ip + ":" + user;
    }

    private String buildIpKey(String ipAddress) {
        return "ip:" + (ipAddress != null ? ipAddress : "unknown");
    }
}
