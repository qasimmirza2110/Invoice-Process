package com.actify.invoice.controller;

import com.actify.invoice.dto.LoginRequest;
import com.actify.invoice.dto.LoginResponse;
import com.actify.invoice.dto.MeResponse;
import com.actify.invoice.security.AuthenticatedUser;
import com.actify.invoice.security.CurrentUserService;
import com.actify.invoice.security.JwtTokenService;
import com.actify.invoice.security.LoginService;
import com.actify.invoice.user.AppUser;
import com.actify.invoice.user.AppUserService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

/**
 * Issues a bearer token at login, returns the current user and supports signing out on all
 * devices.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final LoginService loginService;
    private final JwtTokenService tokenService;
    private final CurrentUserService currentUser;
    private final AppUserService userService;

    public AuthController(LoginService loginService, JwtTokenService tokenService, CurrentUserService currentUser,
                          AppUserService userService) {
        this.loginService = loginService;
        this.tokenService = tokenService;
        this.currentUser = currentUser;
        this.userService = userService;
    }

    /** 200 + token on success; 401 with one generic message on any failure; 429 while locked. */
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        // getRemoteAddr() only - this code never reads X-Forwarded-For itself (anyone could forge it). In the render
        // profile Tomcat may replace the address with the client's, but only for an internal proxy (forward headers).
        AppUser user = loginService.login(body.getEmail(), body.getPassword(), request.getRemoteAddr());
        JwtTokenService.IssuedToken token = tokenService.issueWithExpiry(user);
        LoginResponse response = new LoginResponse(token.getValue(), tokenService.getLifetime().getSeconds(),
                token.getExpiresAt(), MeResponse.from(AuthenticatedUser.from(user)));
        // A response holding a credential must never be stored by a browser or proxy cache.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Pragma", "no-cache").body(response);
    }

    /** "Log out everywhere": every token of this user, in every browser, stops working on its next request. */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutEverywhere() {
        userService.revokeAllTokens(currentUser.require().getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public MeResponse me() {
        return MeResponse.from(currentUser.require());
    }
}
