package com.lc.aiphotoediting.security;

import com.lc.aiphotoediting.auth.UserRepository;
import com.lc.aiphotoediting.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class JwtCookieFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository users;
    private final AppProperties properties;

    public JwtCookieFilter(JwtService jwtService, UserRepository users, AppProperties properties) {
        this.jwtService = jwtService;
        this.users = users;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = tokenFrom(request);
            if (token != null && !token.isBlank()) {
                jwtService.read(token)
                        .flatMap(users::findById)
                        .ifPresent(user -> {
                            var authentication = new UsernamePasswordAuthenticationToken(
                                    user, null, List.of());
                            authentication.setDetails(
                                    new WebAuthenticationDetailsSource().buildDetails(request));
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                        });
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * SSE 等异步请求完成时还会再走一遍过滤器链，默认跳过会让
     * SecurityContext 为空，导致响应已提交后又被 AuthorizationFilter 拒绝。
     */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    private String tokenFrom(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (properties.cookie().name().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
