package com.investedu.smartassistant.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;

/** 授权状态绑定发起登录的浏览器，十分钟过期且只能消费一次。 */
@Service
public class OAuthStateService {
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public OAuthStateService() {
        this(Clock.systemUTC());
    }

    OAuthStateService(Clock clock) {
        this.clock = clock;
    }

    public String issue(String provider, HttpServletRequest request) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        HttpSession session = request.getSession(true);
        synchronized (session) {
            session.setAttribute(key(provider), new PendingState(state, clock.millis() + 600_000));
        }
        return state;
    }

    public boolean consume(String provider, String state, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return false;
        synchronized (session) {
            Object pending = session.getAttribute(key(provider));
            session.removeAttribute(key(provider));
            return pending instanceof PendingState expected && state != null
                    && expected.expiresAt() > clock.millis()
                    && MessageDigest.isEqual(expected.value().getBytes(StandardCharsets.UTF_8),
                            state.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String key(String provider) {
        return OAuthStateService.class.getName() + "." + provider;
    }

    private record PendingState(String value, long expiresAt) implements Serializable {}
}
