package com.actify.invoice.controller;

import com.actify.invoice.cloud.CloudSourceSettings;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Returns public picker settings and any missing configuration for each cloud provider. */
@RestController
@RequestMapping("/api/cloud-sources")
public class CloudSourceController {

    private final CloudSourceSettings settings;

    public CloudSourceController(CloudSourceSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return settings.describeAll();
    }
}
