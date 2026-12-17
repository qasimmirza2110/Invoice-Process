package com.actify.invoice.dto;

import java.time.Instant;

/** Returns the access token, its expiry and the user details needed after login. */
public class LoginResponse {

    private final String accessToken;
    private final long expiresIn;
    private final Instant expiresAt;
    private final MeResponse user;

    public LoginResponse(String accessToken, long expiresInSeconds, Instant expiresAt, MeResponse user) {
        this.accessToken = accessToken;
        this.expiresIn = expiresInSeconds;
        this.expiresAt = expiresAt;
        this.user = user;
    }

    public String getAccessToken() { return accessToken; }
    /** Always "Bearer". */
    public String getTokenType() { return "Bearer"; }
    /** Seconds from now until the token stops working (RFC 6749 style). */
    public long getExpiresIn() { return expiresIn; }
    /** The same moment as an ISO-8601 UTC timestamp, e.g. "2026-10-28T10:30:00Z". */
    public Instant getExpiresAt() { return expiresAt; }
    public MeResponse getUser() { return user; }

    @Override
    public String toString() {
        return "LoginResponse{token hidden}";
    }
}
