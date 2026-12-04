package com.investedu.smartassistant.controller;

import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.service.UserService;
import com.investedu.smartassistant.service.WechatService;
import com.investedu.smartassistant.service.OAuthStateService;
import com.investedu.smartassistant.service.OAuthLoginService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/wechat")
public class WechatController {

    private final WechatService wechatService;
    private final UserService userService;
    private final OAuthStateService stateService;
    private final OAuthLoginService loginService;

    public WechatController(WechatService wechatService, UserService userService,
                            OAuthStateService stateService, OAuthLoginService loginService) {
        this.wechatService = wechatService;
        this.userService = userService;
        this.stateService = stateService;
        this.loginService = loginService;
    }

    /**
     * 前端请求该接口获取授权 URL，然后跳转
     */
    @GetMapping("/auth-url")
    public String getAuthUrl(HttpServletRequest request) {
        String state = stateService.issue("wechat", request);
        return wechatService.getAuthUrl(state);
    }

    /**
     * 微信回调地址，用户扫码后自动跳转到这里
     */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
                                          @RequestParam(required = false) String state,
                                          HttpServletRequest request) {
        if (!stateService.consume("wechat", state, request) || code == null || code.isBlank()) {
            return loginService.failure("invalid_oauth_state");
        }
        try {
            String openid = wechatService.getOpenid(code);
            User user = userService.findOrCreateByOpenid(openid);
            return loginService.success(user, state);
        } catch (Exception e) {
            return loginService.failure("wechat_login_failed");
        }
    }
}
