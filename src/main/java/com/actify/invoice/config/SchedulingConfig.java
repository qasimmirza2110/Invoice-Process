package com.actify.invoice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Runs the extraction worker on a schedule. PostgreSQL tests call the worker directly to control
 * job order.
 */
@Configuration
@EnableScheduling
@Profile("!pgtest")
public class SchedulingConfig {
}
