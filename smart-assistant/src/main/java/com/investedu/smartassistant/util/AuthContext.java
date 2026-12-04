package com.investedu.smartassistant.util;

import com.investedu.smartassistant.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** 复用 JWT 过滤器已加载的用户，拒绝匿名或已停用的身份。 */
@Component
public class AuthContext {
    private User currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof User user)
                || user.getId() == null || !Integer.valueOf(1).equals(user.getStatus())) {
            return null;
        }
        return user;
    }

    public Long currentUserIdOrNull() {
        User user = currentUserOrNull();
        return user == null ? null : user.getId();
    }

    public User requireUser() {
        User user = currentUserOrNull();
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        return user;
    }

    public Long requireUserId() {
        return requireUser().getId();
    }

    public User requireAdmin() {
        User user = requireUser();
        if (!"ADMIN".equals(user.getRole())) throw new AccessDeniedException("需要管理员权限");
        return user;
    }
}
