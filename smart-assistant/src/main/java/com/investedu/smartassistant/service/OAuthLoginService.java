package com.investedu.smartassistant.service;

import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.util.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/** 两种第三方登录共用账号状态检查和前端回跳地址，参数统一编码。 */
@Service
public class OAuthLoginService {
    private final JwtUtil jwtUtil;
    private final String frontendUrl;

    public OAuthLoginService(JwtUtil jwtUtil,
                             @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.jwtUtil = jwtUtil;
        URI uri = URI.create(frontendUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                || uri.getHost() == null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("app.frontend-url 必须是有效的前端站点地址");
        }
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    public ResponseEntity<Void> success(User user, String state) {
        if (!Integer.valueOf(1).equals(user.getStatus())) return failure("account_disabled");
        return redirect(UriComponentsBuilder.fromUriString(frontendUrl + "/auth/login")
                .queryParam("token", "{token}")
                .queryParam("username", "{username}")
                .queryParam("nickname", "{nickname}")
                .queryParam("role", "{role}")
                .queryParam("state", "{state}")
                .encode().buildAndExpand(Map.of(
                        "token", jwtUtil.generateToken(user.getId(), user.getUsername()),
                        "username", user.getUsername(),
                        "nickname", user.getNickname() == null ? "" : user.getNickname(),
                        "role", user.getRole(), "state", state)).toUri());
    }

    public ResponseEntity<Void> failure(String reason) {
        return redirect(UriComponentsBuilder.fromUriString(frontendUrl + "/auth/login")
                .queryParam("error", "{reason}").encode().buildAndExpand(reason).toUri());
    }

    private ResponseEntity<Void> redirect(URI location) {
        return ResponseEntity.status(HttpStatus.FOUND).location(location)
                .header("Cache-Control", "no-store")
                .header("Referrer-Policy", "no-referrer").build();
    }
}
