/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.tools;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.sql.Connection;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The migrations and their revert scripts, side by side in db/migration: every V&lt;n&gt; has its U&lt;n&gt;; Flyway
 * applies only the V scripts (the U ones are left for the admin); and every revert in turn, newest first, takes the
 * schema back to empty, after which the migrations build it again.
 */
class MigrationScriptsTest {

    private static final String SCHEMA = "flowiq";

    @Test
    void everyMigrationHasItsRevertScriptInTheSameFolder() throws Exception {
        PathMatchingResourcePatternResolver r = new PathMatchingResourcePatternResolver();
        Set<String> reverts = new HashSet<>();
        for (Resource u : r.getResources("classpath:db/migration/U*__*.sql")) reverts.add(version(u.getFilename(), "U"));
        Resource[] migrations = r.getResources("classpath:db/migration/V*__*.sql");
        assertTrue(migrations.length > 0);
        for (Resource v : migrations) {
            String version = version(v.getFilename(), "V");
            assertTrue(reverts.contains(version), v.getFilename() + " has no db/migration/U" + version + "__*.sql");
        }
    }

    @Test
    void flywaySkipsTheRevertScriptsAndEveryRevertEmptiesTheSchema() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            String url = pg.getJdbcUrl("postgres", "postgres");
            migrate(url);
            try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
                String latest = DbTool.latestVersion(c, SCHEMA);
                assertNotNull(latest);
                assertFalse(DbTool.tables(c, SCHEMA).isEmpty());
                try (var rs = s.executeQuery("select count(*) from flowiq.flyway_schema_history where script like 'U%'")) {
                    rs.next();
                    assertEquals(0, rs.getInt(1), "Flyway must never apply a revert script");
                }
                s.execute("insert into flowiq.brands (code, name) values ('ACME', 'Acme')");

                for (int v = Integer.parseInt(latest); v >= 1; v--) {
                    FlywayRevertTool.revert(c, SCHEMA, String.valueOf(v));
                }
                assertNull(DbTool.latestVersion(c, SCHEMA), "no migration left in the history");
                assertEquals(List.of("flyway_schema_history"), DbTool.tables(c, SCHEMA), "only Flyway's history is left");
                assertThrows(IllegalStateException.class, () -> FlywayRevertTool.revert(c, SCHEMA, "1"), "nothing left to revert");

                migrate(url);
                assertEquals(latest, DbTool.latestVersion(c, SCHEMA));
                s.execute("insert into flowiq.brands (code, name) values ('ACME', 'Acme')");
            }
        }
    }

    private static void migrate(String url) {
        Flyway.configure().dataSource(url, "postgres", "postgres").schemas(SCHEMA).defaultSchema(SCHEMA)
                .createSchemas(true).locations("classpath:db/migration").load().migrate();
    }

    private static String version(String file, String prefix) {
        Matcher m = Pattern.compile("^" + prefix + "(\\d+)__").matcher(file);
        assertTrue(m.find(), file);
        return m.group(1);
    }
}
