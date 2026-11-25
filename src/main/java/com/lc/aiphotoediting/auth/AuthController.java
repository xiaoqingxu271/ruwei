package com.lc.aiphotoediting.auth;

import com.lc.aiphotoediting.auth.dto.Credentials;
import com.lc.aiphotoediting.auth.dto.UserOut;
import com.lc.aiphotoediting.security.AuthCookie;
import com.lc.aiphotoediting.security.JwtService;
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

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final AuthCookie authCookie;

    public AuthController(AuthService authService, JwtService jwtService, AuthCookie authCookie) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.authCookie = authCookie;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserOut register(@Valid @RequestBody Credentials credentials, HttpServletResponse response) {
        User user = authService.register(credentials.username(), credentials.password());
        startSession(response, user);
        return UserOut.from(user);
    }

    @PostMapping("/login")
    public UserOut login(@Valid @RequestBody Credentials credentials, HttpServletResponse response) {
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
}
