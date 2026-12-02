-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- REVERT of V1__flowiq_schema.sql. NEVER run by Flyway (community Flyway only runs V<n>__ scripts): an ADMIN runs it
-- by hand, on purpose, with
--     db-tools/revert-migration.ps1 -Version 1
-- which refuses unless V1 is the latest migration applied (revert V2, V3... first, newest first).
-- In psql / pgAdmin instead: run "set search_path to flowiq;" first, then this whole script in one transaction.
--
-- LOSES EVERYTHING: every brand, product, user, menu tick, work item, history row and document. Take a backup first
-- (pg_dump -n flowiq). It drops V1's tables in the reverse order of their foreign keys; the schema and
-- flyway_schema_history stay, so the next backend start creates V1 again on an empty schema.

drop table if exists document_assets;
drop table if exists document_sections;
drop table if exists documents;
drop table if exists change_history;
drop table if exists work_items;
drop table if exists item_counters;
drop table if exists menu_access;
drop table if exists menus;
drop table if exists app_users;
drop table if exists products;
drop table if exists brands;

delete from flyway_schema_history where version = '1';
