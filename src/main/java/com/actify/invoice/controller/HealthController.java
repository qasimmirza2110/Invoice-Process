package com.actify.invoice.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.Map;

/**
 * Lets Render check that the web server responds. Database and Gemini availability need separate
 * checks.
 */
@RestController
public class HealthController {

    public static final String PATH = "/api/health";

    @GetMapping(PATH)
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Collections.singletonMap("status", "UP"));
    }
}
