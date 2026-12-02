package com.zjsru.sy3.controller;

import com.zjsru.sy3.config.AiDemoProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * 向所有 Thymeleaf 视图注入当前登录用户名、角色与演示开关状态。
 */
@ControllerAdvice
@RequiredArgsConstructor
public class NavigationAdvice {

    private final AiDemoProperties aiDemoProperties;

    @ModelAttribute("navUsername")
    public String navUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "";
        }
        return auth.getName();
    }

    @ModelAttribute("navRole")
    public String navRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "";
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .findFirst()
                .orElse("");
    }

    @ModelAttribute("aiDemoMode")
    public boolean aiDemoMode() {
        return aiDemoProperties.isDemoMode();
    }
}
