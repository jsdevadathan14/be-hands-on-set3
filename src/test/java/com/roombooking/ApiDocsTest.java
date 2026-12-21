package com.roombooking;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Swagger stays reachable and documents every endpoint. When you add an endpoint, add its path here.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiDocsTest {

    /** Every endpoint path the API exposes, as it appears in /v3/api-docs. */
    static final Set<String> EXPECTED_PATHS = Set.of(
            // Q1: Room Booking API
            "/api/rooms",
            "/api/rooms/{roomId}/bookings",
            "/api/bookings",
            "/api/bookings/{id}",
            // Q2: Free Slots & Safe Booking
            "/api/availability/free-slots");

    @Autowired
    TestRestTemplate http;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("GET /v3/api-docs returns 200 with the API title")
    void apiDocsLoad() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/v3/api-docs", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode docs = objectMapper.readTree(response.getBody());
        assertThat(docs.path("info").path("title").asText()).isEqualTo("Meeting Room Booking Service");
    }

    @Test
    @DisplayName("GET /swagger-ui/index.html returns 200")
    void swaggerUiLoads() {
        ResponseEntity<String> response = http.getForEntity("/swagger-ui/index.html", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("swagger-ui");
    }

    @Test
    @DisplayName("/v3/api-docs lists every expected endpoint path")
    void apiDocsListEveryExpectedPath() throws Exception {
        assertThat(documentedPaths()).containsAll(EXPECTED_PATHS);
    }

    @Test
    @DisplayName("Every com.roombooking controller path is documented and listed in EXPECTED_PATHS")
    void everyControllerPathIsDocumented() throws Exception {
        Set<String> controllerPaths = new HashSet<>();
        handlerMapping.getHandlerMethods().forEach((info, method) -> {
            if (method.getBeanType().getPackageName().startsWith("com.roombooking")) {
                controllerPaths.addAll(info.getPatternValues());
            }
        });

        assertThat(documentedPaths()).containsAll(controllerPaths);
        assertThat(EXPECTED_PATHS).containsAll(controllerPaths);
    }

    private Set<String> documentedPaths() throws Exception {
        String body = http.getForObject("/v3/api-docs", String.class);
        Set<String> paths = new HashSet<>();
        objectMapper.readTree(body).path("paths").fieldNames().forEachRemaining(paths::add);
        return paths;
    }
}
