-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- REVERT of V2__brand_products_user_brands_owner.sql. NEVER run by Flyway: an ADMIN runs it by hand with
--     db-tools/revert-migration.ps1 -Version 2
-- (in psql: "set search_path to flowiq;" first, then this whole script in one transaction).
--
-- Loses the brand -> product and team member -> brand mappings. Every OWNER becomes an ADMIN (the role did not exist
-- before V2), so nobody loses access. Take V2 and U2 out of db/migration afterwards, and deploy a backend without
-- the OWNER role, or the next start applies V2 again.

drop table if exists user_brands;
drop table if exists brand_products;

update app_users set role = 'ADMIN' where role = 'OWNER';
alter table app_users drop constraint app_users_role_chk;
alter table app_users add constraint app_users_role_chk
    check (role in ('ADMIN', 'MANAGER', 'DEVELOPER', 'TESTER', 'BRAND'));

delete from flyway_schema_history where version = '2';
