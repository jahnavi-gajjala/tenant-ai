package com.tenantbot.api;

import com.tenantbot.service.AuthService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final String COOKIE = "TB_SESSION";
    private final AuthService auth;
    private final boolean secureCookie;
    private final int lifetimeDays;

    public AuthController(AuthService auth, @Value("${app.session.cookie-secure:false}") boolean secureCookie,
                          @Value("${app.session.lifetime-days:7}") int lifetimeDays) {
        this.auth = auth; this.secureCookie = secureCookie; this.lifetimeDays = lifetimeDays;
    }

    public record RegisterRequest(@NotBlank @Size(max=160) String name, @NotBlank @Email String email, @NotBlank @Size(min=10,max=72) String password) {}
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> register(@Valid @RequestBody RegisterRequest body, HttpServletResponse response) {
        AuthService.Account account = auth.register(body.name(), body.email(), body.password());
        response.setHeader("Cache-Control", "no-store");
        setCookie(response, account.sessionToken());
        return Map.of("tenantId", account.tenantId(), "tenantName", account.tenantName(),
            "email", account.email(), "widgetApiKey", account.widgetApiKey());
    }

    @PostMapping("/login")
    Map<String,Object> login(@Valid @RequestBody LoginRequest body, HttpServletResponse response) {
        AuthService.Account account = auth.login(body.email(), body.password());
        setCookie(response, account.sessionToken());
        return Map.of("tenantId", account.tenantId(), "tenantName", account.tenantName(), "email", account.email());
    }

    @GetMapping("/me")
    Map<String,Object> me(HttpServletRequest request) {
        AuthService.Profile profile = auth.findProfile(readCookie(request));
        if (profile == null) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in");
        return Map.of("tenantId", profile.tenantId(), "tenantName", profile.tenantName(), "email", profile.email());
    }

    @PostMapping("/widget-key/rotate")
    Map<String,Object> rotateWidgetKey(HttpServletRequest request, HttpServletResponse response) {
        var tenantId = auth.findTenantId(readCookie(request));
        if (tenantId == null) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in");
        response.setHeader("Cache-Control", "no-store");
        return Map.of("widgetApiKey", auth.rotateWidgetApiKey(tenantId));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        auth.logout(readCookie(request)); clearCookie(response);
    }

    public static String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        return Arrays.stream(cookies).filter(c -> COOKIE.equals(c.getName())).map(Cookie::getValue).findFirst().orElse(null);
    }
    private void setCookie(HttpServletResponse response, String token) {
        response.addHeader("Set-Cookie", COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + (lifetimeDays*24*60*60) + (secureCookie ? "; Secure" : ""));
    }
    private void clearCookie(HttpServletResponse response) {
        response.addHeader("Set-Cookie", COOKIE + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0" + (secureCookie ? "; Secure" : ""));
    }
}
