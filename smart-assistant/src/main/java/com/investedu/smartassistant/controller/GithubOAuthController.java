package com.investedu.smartassistant.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.service.UserService;
import com.investedu.smartassistant.service.OAuthStateService;
import com.investedu.smartassistant.service.OAuthLoginService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/oauth/github")
public class GithubOAuthController {

    @Value("${github.client-id}")
    private String clientId;

    @Value("${github.client-secret}")
    private String clientSecret;

    @Value("${github.redirect-uri}")
    private String redirectUri;

    private final UserService userService;
    private final OAuthStateService stateService;
    private final OAuthLoginService loginService;
    private final RestTemplate restTemplate = com.investedu.smartassistant.util.HttpClients.bounded();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GithubOAuthController(UserService userService, OAuthStateService stateService,
                                  OAuthLoginService loginService) {
        this.userService = userService;
        this.stateService = stateService;
        this.loginService = loginService;
    }

    // 获取授权链接
    @GetMapping("/login-url")
    public String loginUrl(HttpServletRequest request) {
        if (clientId.isBlank() || clientSecret.isBlank()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "GitHub 登录尚未配置，请使用账号密码登录");
        return UriComponentsBuilder.fromUriString("https://github.com/login/oauth/authorize")
                .queryParam("client_id", "{clientId}").queryParam("redirect_uri", "{redirectUri}")
                .queryParam("scope", "read:user").queryParam("state", "{state}")
                .encode().buildAndExpand(Map.of("clientId", clientId, "redirectUri", redirectUri,
                        "state", stateService.issue("github", request))).toUriString();
    }

    // 回调处理
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
                                          @RequestParam(required = false) String state,
                                          HttpServletRequest request) {
        if (!stateService.consume("github", state, request) || code == null || code.isBlank()) {
            return loginService.failure("invalid_oauth_state");
        }
        try {
            // 1. 用 code 换 access_token
            String tokenUrl = "https://github.com/login/oauth/access_token";
            Map<String, String> tokenRequest = new HashMap<>();
            tokenRequest.put("client_id", clientId);
            tokenRequest.put("client_secret", clientSecret);
            tokenRequest.put("code", code);
            tokenRequest.put("redirect_uri", redirectUri);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));
            HttpEntity<Map<String, String>> entity = new HttpEntity<>(tokenRequest, headers);
            ResponseEntity<String> tokenResponse = restTemplate.postForEntity(tokenUrl, entity, String.class);

            // 解析 access_token（返回可能是URL编码格式）
            String accessToken = extractAccessToken(tokenResponse.getBody());
            if (accessToken.isBlank()) throw new IllegalStateException("GitHub 未返回访问凭据");

            // 2. 调用 GitHub API 获取用户信息
            String userApiUrl = "https://api.github.com/user";
            HttpHeaders userHeaders = new HttpHeaders();
            userHeaders.set("Authorization", "Bearer " + accessToken);
            HttpEntity<Void> userEntity = new HttpEntity<>(userHeaders);
            ResponseEntity<String> userResponse = restTemplate.exchange(userApiUrl, HttpMethod.GET, userEntity, String.class);
            JsonNode userJson = objectMapper.readTree(userResponse.getBody());
            Long githubId = userJson.get("id").asLong();
            String username = userJson.get("login").asText();

            // 3. 查找或创建用户
            User user = userService.findOrCreateByGithubId(githubId, username);

            return loginService.success(user, state);
        } catch (Exception e) {
            return loginService.failure("github_login_failed");
        }
    }

    private String extractAccessToken(String body) {
        if (body == null || body.isBlank()) return "";
        if (body.stripLeading().startsWith("{")) {
            try {
                return objectMapper.readTree(body).path("access_token").asText("");
            } catch (Exception error) {
                return "";
            }
        }
        // GitHub 返回格式可能是 access_token=xxx&scope=xxx&token_type=bearer
        String[] parts = body.split("&");
        for (String part : parts) {
            if (part.startsWith("access_token=")) {
                return URLDecoder.decode(part.substring("access_token=".length()), StandardCharsets.UTF_8);
            }
        }
        return "";
    }
}
