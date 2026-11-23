package com.eottabom.letmecode.example.warmup;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(String stubUrl, boolean logRequests) {
}
