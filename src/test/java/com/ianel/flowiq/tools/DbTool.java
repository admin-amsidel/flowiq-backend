/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.tools;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * The live database for the admin tools: DB_URL / DB_USERNAME / DB_PASSWORD / DB_SCHEMA (environment or -D system
 * properties), else spring.datasource.* from secrets.properties, else the defaults of application.properties.
 */
final class DbTool {

    private DbTool() {
    }

    static Connection connect() throws SQLException, IOException {
        Properties secrets = new Properties();
        Path file = Path.of("secrets.properties");
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                secrets.load(in);
            }
        }
        String url = setting("DB_URL", secrets.getProperty("spring.datasource.url"), "jdbc:postgresql://localhost:5432/postgres");
        String user = setting("DB_USERNAME", secrets.getProperty("spring.datasource.username"), "postgres");
        String password = setting("DB_PASSWORD", secrets.getProperty("spring.datasource.password"), "");
        System.out.println("Connecting to " + url + " as " + user);
        return DriverManager.getConnection(url, user, password);
    }

    static String schema() {
        return setting("DB_SCHEMA", null, "flowiq");
    }

    static String q(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    static String latestVersion(Connection c, String schema) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("select version from " + q(schema)
                + ".flyway_schema_history where success and version is not null order by installed_rank desc limit 1")) {
            return r.next() ? r.getString(1) : null;
        }
    }

    static List<String> tables(Connection c, String schema) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                "select table_name from information_schema.tables where table_schema = '" + schema.replace("'", "''")
                        + "' and table_type = 'BASE TABLE' order by table_name")) {
            while (r.next()) out.add(r.getString(1));
        }
        return out;
    }

    private static String setting(String name, String fromSecrets, String fallback) {
        String v = System.getProperty(name);
        if (v == null || v.isBlank()) v = System.getenv(name);
        if (v == null || v.isBlank()) v = fromSecrets;
        return v == null || v.isBlank() ? fallback : v;
    }
}
