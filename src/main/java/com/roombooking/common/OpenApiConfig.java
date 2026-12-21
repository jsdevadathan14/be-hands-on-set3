package com.roombooking.common;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** API metadata shown in Swagger UI (/swagger-ui/index.html) and /v3/api-docs. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI roomBookingOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Meeting Room Booking Service")
                .version("v1")
                .description("""
                        Backend Hands-on Coding: Set 3 (Java / Spring Boot).
                        Book meeting rooms (Q1: Room Booking API) and find times when people can meet, \
                        with booking that stays safe under simultaneous use and retries \
                        (Q2: Free Slots & Safe Booking).
                        Bookings are on a single day within working hours 09:00–18:00, in 15-minute steps, \
                        for at most 4 hours. All errors use one JSON format (ApiError)."""));
    }
}
