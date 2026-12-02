-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- REVERT of V3__item_comments_attachments.sql. NEVER run by Flyway: an ADMIN runs it by hand with
--     db-tools/revert-migration.ps1 -Version 3
-- (in psql: "set search_path to flowiq;" first, then this whole script in one transaction).
--
-- LOSES every comment and every uploaded file of every item. Back up first (pg_dump -n flowiq). The change history
-- keeps its COMMENT / UPLOAD rows. Take V3 and U3 out of db/migration afterwards, and deploy a backend without
-- comments and files, or the next start applies V3 again.

drop table if exists item_attachments;
drop table if exists item_comments;

delete from flyway_schema_history where version = '3';
