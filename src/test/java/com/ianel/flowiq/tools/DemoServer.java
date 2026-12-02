/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.tools;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

/**
 * The whole backend on http://localhost:8095 with a throwaway PostgreSQL (no database to install), kept running for a
 * while: to try FLOWIQ end to end. Everything is lost when it stops. Never runs in a normal build.
 * <pre>./mvnw test -Dtest=DemoServer -Ddemo.minutes=60</pre> (another port: -Ddemo.port=8096)
 * Sign in as admin / Flow@2026 (asked to change it at once). The web app (npm start, http://localhost:4310) talks to it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=${demo.port:8095}", "app.cors.allowed-origins=http://localhost:*", "app.login.max-failed-attempts=50"})
@ActiveProfiles("test")
class DemoServer {

    private static EmbeddedPostgres pg;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) throws IOException {
        if (pg == null) pg = EmbeddedPostgres.builder().start();
        r.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
    }

    @AfterAll
    static void stop() throws IOException {
        if (pg != null) pg.close();
    }

    @Test
    @EnabledIfSystemProperty(named = "demo.minutes", matches = "\\d+")
    void run() throws InterruptedException {
        long minutes = Long.parseLong(System.getProperty("demo.minutes"));
        System.out.println("DEMO SERVER READY on http://localhost:8095 for " + minutes + " minutes");
        Thread.sleep(minutes * 60_000);
    }
}
