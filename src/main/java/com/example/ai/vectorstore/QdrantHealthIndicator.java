package com.example.ai.vectorstore;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reports Qdrant readiness through Actuator without exposing dependency error details.
 */
public final class QdrantHealthIndicator implements HealthIndicator {

    private final RestClient client;

    public QdrantHealthIndicator(RestClient client) {
        this.client = client;
    }

    @Override
    public Health health() {
        try {
            client.get().uri("/readyz").retrieve().toBodilessEntity();
            return Health.up().build();
        } catch (RestClientException e) {
            return Health.down().build();
        }
    }
}
