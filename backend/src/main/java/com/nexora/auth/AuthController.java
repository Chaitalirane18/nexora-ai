package com.nexora.auth;

import com.nexora.auth.AuthDtos.*;
import com.nexora.common.ApiResponse;
import com.nexora.common.AppProps;
import com.nexora.common.TenantContext;
import jakarta.validation.Valid;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    static final String COOKIE = "nexora_refresh";
    private final AuthService auth;
    private final AppProps props;

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(props.cookieSecure()).sameSite("Strict").path("/api/v1/auth").maxAge(maxAge).build();
    }

    private ResponseEntity<ApiResponse<TokenResponse>> session(HttpStatus status, Session s) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(s.refreshToken(), Duration.ofDays(props.jwt().refreshDays())).toString())
                .body(ApiResponse.ok(new TokenResponse(s.accessToken())));
    }

    @PostMapping("/register")
    ResponseEntity<ApiResponse<TokenResponse>> register(@Valid @RequestBody Register r) { return session(HttpStatus.CREATED, auth.register(r)); }

    @PostMapping("/login")
    ResponseEntity<ApiResponse<TokenResponse>> login(@Valid @RequestBody Login r) { return session(HttpStatus.OK, auth.login(r)); }

    @PostMapping("/refresh")
    ResponseEntity<ApiResponse<TokenResponse>> refresh(@CookieValue(name = COOKIE, required = false) String token) { return session(HttpStatus.OK, auth.refresh(token)); }

    @PostMapping("/logout")
    ResponseEntity<ApiResponse<Void>> logout(@CookieValue(name = COOKIE, required = false) String token) {
        auth.logout(token);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()).body(ApiResponse.ok(null));
    }

    @PostMapping("/switch-organization")
    ResponseEntity<ApiResponse<TokenResponse>> switchOrg(@Valid @RequestBody SwitchOrg r, @CookieValue(name = COOKIE, required = false) String token) {
        return session(HttpStatus.OK, auth.switchOrg(TenantContext.userId(), r.organizationId(), token));
    }

    @PostMapping("/organizations")
    ResponseEntity<ApiResponse<TokenResponse>> createOrg(@Valid @RequestBody NewOrg r, @CookieValue(name = COOKIE, required = false) String token) {
        var userId = TenantContext.userId();
        return session(HttpStatus.CREATED, auth.switchOrg(userId, auth.createOrganizationFor(userId, r.name()), token));
    }

    @PostMapping("/forgot-password")
    ApiResponse<Void> forgot(@Valid @RequestBody Forgot r) {
        auth.forgotPassword(r.email());
        return ApiResponse.ok(null);
    }

    @PostMapping("/reset-password")
    ApiResponse<Void> reset(@Valid @RequestBody Reset r) {
        auth.resetPassword(r);
        return ApiResponse.ok(null);
    }

    @PostMapping("/accept-invitation")
    ResponseEntity<ApiResponse<TokenResponse>> accept(@Valid @RequestBody AcceptInvitation r) { return session(HttpStatus.OK, auth.acceptInvitation(r)); }

    @GetMapping("/me")
    ApiResponse<Me> me() { return ApiResponse.ok(auth.me()); }

    @PutMapping("/profile")
    ApiResponse<Me> profile(@Valid @RequestBody UpdateProfile r) {
        auth.updateProfile(r);
        return ApiResponse.ok(auth.me());
    }

    @PostMapping("/change-password")
    ApiResponse<Void> changePassword(@Valid @RequestBody ChangePassword r) {
        auth.changePassword(TenantContext.userId(), r);
        return ApiResponse.ok(null);
    }
}
