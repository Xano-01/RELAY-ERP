package com.relay.system.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.nio.file.Path;
import java.util.List;

@ConfigurationProperties("relay.auth")
public record AuthProperties(String issuer, long accessSeconds, long refreshSeconds,
                             List<String> allowedOrigins, Path keysFile, String bootstrapPassword, boolean localHttpCookie) {}

