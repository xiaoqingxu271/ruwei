package com.lc.aiphotoediting.auth;

import com.lc.aiphotoediting.auth.dto.Credentials;
import com.lc.aiphotoediting.auth.dto.UserOut;
import com.lc.aiphotoediting.common.TooManyRequestsException;
import com.lc.aiphotoediting.config.LimitsProperties;
import com.lc.aiphotoediting.security.AuthCookie;
import com.lc.aiphotoediting.security.JwtService;
import com.lc.aiphotoediting.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final AuthCookie authCookie;
    private final RateLimiter rateLimiter;
    private final LimitsProperties limits;

    public AuthController(AuthService authService, JwtService jwtService, AuthCookie authCookie,
                          RateLimiter rateLimiter, LimitsProperties limits) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.authCookie = authCookie;
        this.rateLimiter = rateLimiter;
        this.limits = limits;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserOut register(@Valid @RequestBody Credentials credentials,
                            HttpServletRequest request, HttpServletResponse response) {
        checkRate(request, "register", limits.registerPerHour(), Duration.ofHours(1),
                "注册过于频繁，请稍后再试");
        User user = authService.register(credentials.username(), credentials.password());
        startSession(response, user);
        return UserOut.from(user);
    }

    @PostMapping("/login")
    public UserOut login(@Valid @RequestBody Credentials credentials,
                         HttpServletRequest request, HttpServletResponse response) {
        checkRate(request, "login", limits.loginPerFiveMinutes(), Duration.ofMinutes(5),
                "登录过于频繁，请稍后再试");
        User user = authService.authenticate(credentials.username(), credentials.password());
        startSession(response, user);
        return UserOut.from(user);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, authCookie.clear().toString());
    }

    @GetMapping("/me")
    public UserOut me(@AuthenticationPrincipal User user) {
        return UserOut.from(user);
    }

    private void startSession(HttpServletResponse response, User user) {
        String token = jwtService.issue(user.getId());
        response.addHeader(HttpHeaders.SET_COOKIE, authCookie.session(token).toString());
    }

    private void checkRate(HttpServletRequest request, String action, int limit,
                           Duration window, String message) {
        if (!limits.enabled()) {
            return;
        }
        if (!rateLimiter.tryAcquire("rate:auth:" + action + ":" + clientIp(request), limit, window)) {
            throw new TooManyRequestsException(message);
        }
    }

    /**
     * Nginx 会把真实客户端地址写进 X-Real-IP；应用端口只绑回环，直接请求时才回退到 remoteAddr。
     */
    private static String clientIp(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        if (isIpLiteral(realIp)) {
            return realIp.strip();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",", 2)[0].strip();
            if (isIpLiteral(first)) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }

    private static boolean isIpLiteral(String value) {
        return value != null && value.strip().matches("[0-9a-fA-F:.]{3,45}");
    }
}
