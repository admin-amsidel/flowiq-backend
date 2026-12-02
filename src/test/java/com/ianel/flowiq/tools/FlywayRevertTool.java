/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * ADMIN TOOL: reverts the LATEST Flyway migration with its revert script, by hand and on purpose
 * (db-tools/revert-migration.ps1 -Version n). Never runs in a normal build (it needs -Ddb.revert=n), and the backend
 * never runs revert scripts: they sit beside the migrations in db/migration as U&lt;n&gt;__what.sql, a name community
 * Flyway does not pick up.
 * <p>
 * The revert takes the change back AND deletes V&lt;n&gt; from flyway_schema_history. This refuses unless that version
 * is the latest applied, runs the script in one transaction, and keeps it only if the history then ends below it.
 * <p>
 * Order: back up (pg_dump); stop the backend; revert; take V&lt;n&gt; (and U&lt;n&gt;) out of the code, or the next
 * start applies it again.
 */
class FlywayRevertTool {

    @Test
    @EnabledIfSystemProperty(named = "db.revert", matches = "\\d+")
    void revert() throws Exception {
        try (Connection c = DbTool.connect()) {
            revert(c, DbTool.schema(), System.getProperty("db.revert"));
        }
    }

    static void revert(Connection c, String schema, String version) throws SQLException, IOException {
        c.setAutoCommit(false);
        try (Statement s = c.createStatement()) {
            s.execute("set local search_path to " + DbTool.q(schema));
            String latest = DbTool.latestVersion(c, schema);
            if (!version.equals(latest)) {
                throw new IllegalStateException("V" + version + " is not the latest migration applied in " + schema
                        + " (the latest is V" + latest + "): only the latest can be reverted, one at a time");
            }
            s.execute(revertScript(version));
            String now = DbTool.latestVersion(c, schema);
            if (now != null && Integer.parseInt(now) >= Integer.parseInt(version)) {
                c.rollback();
                throw new IllegalStateException("After U" + version + " Flyway's history still ends at V" + now
                        + ": the revert script must delete its version's row; nothing was changed");
            }
            c.commit();
            System.out.println("Reverted V" + version + " in " + schema + "; Flyway's history now ends at "
                    + (now == null ? "nothing" : "V" + now) + ". Take V" + version + " out of db/migration before the next start,"
                    + " or it is applied again.");
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(true);
        }
    }

    static String revertScript(String version) throws IOException {
        Resource[] found = new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/U" + version + "__*.sql");
        if (found.length != 1) {
            throw new IllegalStateException("Expected one db/migration/U" + version + "__*.sql, found " + found.length);
        }
        return found[0].getContentAsString(StandardCharsets.UTF_8);
    }
}
