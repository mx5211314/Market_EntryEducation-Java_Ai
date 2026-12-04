package com.investedu.smartassistant.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Date;

@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private Long expiration;

    public String generateToken(Long userId, String username) {
        if (userId == null || userId <= 0 || username == null || username.isBlank()) {
            throw new IllegalArgumentException("签发令牌需要有效的用户身份");
        }
        return Jwts.builder()
                .setSubject(username)
                .claim("uid", userId.toString())
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(SignatureAlgorithm.HS512, secret)
                .compact();
    }

    /** 旧版令牌没有用户 ID，必须重新登录，不能再按可复用的用户名恢复身份。 */
    public Long getUserIdFromToken(String token) {
        try {
            Claims claims = Jwts.parser().setSigningKey(secret).parseClaimsJws(token).getBody();
            Object raw = claims.get("uid");
            if (!(raw instanceof String id) || !id.matches("[1-9][0-9]*")
                    || claims.getSubject() == null || claims.getSubject().isBlank()) return null;
            return Long.parseLong(id);
        } catch (Exception e) {
            return null;
        }
    }

    public boolean validateToken(String token) {
        return getUserIdFromToken(token) != null;
    }
}
