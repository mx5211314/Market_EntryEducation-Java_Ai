package com.investedu.smartassistant.filter;

import com.investedu.smartassistant.entity.User;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/** 单实例的请求限速与 AI 并发保护；异步连接结束后归还并发名额。 */
@Component
public class RequestProtectionFilter extends OncePerRequestFilter {
    private record Window(long started, int count) {}
    private final Map<String, Window> windows = new LinkedHashMap<>();
    private final Map<Long, Integer> activeUsers = new java.util.HashMap<>();
    private final Semaphore aiSlots;
    private final int aiPerMinute, authPerMinute;

    public RequestProtectionFilter(@Value("${app.limits.ai-concurrency:8}") int concurrency,
                                   @Value("${app.limits.ai-per-minute:20}") int aiPerMinute,
                                   @Value("${app.limits.auth-per-minute:20}") int authPerMinute) {
        this.aiSlots = new Semaphore(concurrency);
        this.aiPerMinute = aiPerMinute;
        this.authPerMinute = authPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if (path.isEmpty()) path = request.getRequestURI();
        boolean auth = "POST".equals(request.getMethod()) && (path.equals("/api/auth/login") || path.equals("/api/auth/register"));
        if (auth && !allow("auth:" + request.getRemoteAddr(), authPerMinute)) { reject(response, 429, "操作过于频繁，请一分钟后重试"); return; }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = authentication != null && authentication.getPrincipal() instanceof User value ? value : null;
        if (user != null && "POST".equals(request.getMethod()) && path.equals("/api/upload")
                && !allow("upload:" + user.getId(), 30)) { reject(response, 429, "上传过于频繁，请一分钟后重试"); return; }
        boolean ai = ("POST".equals(request.getMethod()) && (path.equals("/api/chat") || path.equals("/api/chat/stream")
                || path.equals("/api/agent/guidance") || path.equals("/api/agent/graph") || path.equals("/api/chat/analyze-session")
                || (path.startsWith("/api/user/diary/") && path.endsWith("/coach"))))
                || ("GET".equals(request.getMethod()) && path.startsWith("/api/chat/analyze-session/"));
        if (user == null || !ai) { chain.doFilter(request, response); return; }
        if (!allow("ai:" + user.getId(), aiPerMinute)) { reject(response, 429, "提问过于频繁，请一分钟后重试"); return; }
        synchronized (activeUsers) {
            if (activeUsers.getOrDefault(user.getId(), 0) >= 2) { reject(response, 429, "已有问题正在处理，请稍后重试"); return; }
            if (!aiSlots.tryAcquire()) { reject(response, 503, "当前咨询较多，请稍后重试"); return; }
            activeUsers.merge(user.getId(), 1, Integer::sum);
        }
        AtomicBoolean released = new AtomicBoolean();
        Runnable release = () -> {
            if (!released.compareAndSet(false, true)) return;
            synchronized (activeUsers) { activeUsers.computeIfPresent(user.getId(), (id, count) -> count == 1 ? null : count - 1); }
            aiSlots.release();
        };
        try { chain.doFilter(request, response); } finally {
            if (!request.isAsyncStarted()) release.run();
            else {
                AsyncListener listener = new AsyncListener() {
                    public void onComplete(AsyncEvent event) { release.run(); }
                    public void onTimeout(AsyncEvent event) { release.run(); }
                    public void onError(AsyncEvent event) { release.run(); }
                    public void onStartAsync(AsyncEvent event) { event.getAsyncContext().addListener(this); }
                };
                try { request.getAsyncContext().addListener(listener); } catch (IllegalStateException completed) { release.run(); }
            }
        }
    }

    private synchronized boolean allow(String key, int limit) {
        long now = System.nanoTime();
        Window window = windows.get(key);
        if (window == null || now - window.started >= 60_000_000_000L) {
            if (windows.size() >= 10_000 && window == null) windows.remove(windows.keySet().iterator().next());
            windows.put(key, new Window(now, 1));
            return true;
        }
        if (window.count >= limit) return false;
        windows.put(key, new Window(window.started, window.count + 1));
        return true;
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setHeader("Retry-After", status == 429 ? "60" : "5");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + message + "\"}");
    }
}
