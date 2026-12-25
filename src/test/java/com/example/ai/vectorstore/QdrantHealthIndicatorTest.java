package com.example.ai.vectorstore;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;

class QdrantHealthIndicatorTest {

    @Test
    void reportsUpWhenQdrantIsReady() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://qdrant:6333");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://qdrant:6333/readyz"))
                .andExpect(method(GET))
                .andRespond(withSuccess("ready", null));

        var health = new QdrantHealthIndicator(builder.build()).health();

        assertEquals(Status.UP, health.getStatus());
        server.verify();
    }

    @Test
    void reportsDownWithoutExposingDependencyResponseWhenQdrantFails() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://qdrant:6333");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://qdrant:6333/readyz"))
                .andRespond(withServerError().body("api_key=private-value"));

        var health = new QdrantHealthIndicator(builder.build()).health();

        assertEquals(Status.DOWN, health.getStatus());
        assertTrue(health.getDetails().isEmpty());
        server.verify();
    }
}
