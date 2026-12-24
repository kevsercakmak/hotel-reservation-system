package com.hotel.reservation.security;

import com.hotel.reservation.exception.CokFazlaIstekHatasi;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class GirisHizSinirlayici {

    private static final long LOGIN_WINDOW_MS = 5 * 60 * 1000L;     // 5 dakika
    private static final int LOGIN_MAX_PER_KEY = 10;                // IP + kullanıcı adı başına
    private static final int LOGIN_MAX_PER_IP = 25;                 // IP başına

    private static final long REGISTER_WINDOW_MS = 10 * 60 * 1000L; // 10 dakika
    private static final int REGISTER_MAX_PER_IP = 5;

    private final ConcurrentHashMap<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    public void checkLoginAllowed(String clientIp, String username) {
        String ip = normalize(clientIp);
        String user = normalize(username);
        enforce("login:ip:" + ip, LOGIN_MAX_PER_IP, LOGIN_WINDOW_MS,
                "Çok fazla giriş denemesi yapıldı. Lütfen birkaç dakika sonra tekrar deneyin.");
        enforce("login:key:" + ip + ":" + user, LOGIN_MAX_PER_KEY, LOGIN_WINDOW_MS,
                "Bu hesap için çok fazla giriş denemesi yapıldı. Lütfen 5 dakika bekleyin.");
    }

    public void resetLoginKey(String clientIp, String username) {
        attempts.remove("login:key:" + normalize(clientIp) + ":" + normalize(username));
    }

    public void checkRegisterAllowed(String clientIp) {
        enforce("register:ip:" + normalize(clientIp), REGISTER_MAX_PER_IP, REGISTER_WINDOW_MS,
                "Çok fazla kayıt denemesi yapıldı. Lütfen daha sonra tekrar deneyin.");
    }

    private void enforce(String key, int maxAttempts, long windowMs, String message) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > windowMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAttempts) {
                throw new CokFazlaIstekHatasi(message);
            }
            timestamps.addLast(now);
        }
    }

    private String normalize(String value) {
        return value == null ? "unknown" : value.trim().toLowerCase();
    }
}
