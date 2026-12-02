-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- Brand -> product -> assignee mapping, and the OWNER role.
--   brand_products: the products each brand uses (an item of the brand may only be for one of them, once any are set)
--   user_brands:    the brands each team member (Manager, Developer, Tester) works on; only they can be assigned the
--                   brand's items. Admins and owners can always be assigned.
--   OWNER:          a role with the same rights as ADMIN (every menu, delete); only an owner makes other owners.
-- Revert: U2__brand_products_user_brands_owner.sql in this same folder (run by hand by an admin, never by Flyway).

create table brand_products (
    brand_id   bigint not null references brands (id) on delete cascade,
    product_id bigint not null references products (id) on delete cascade,
    primary key (brand_id, product_id)
);

create index brand_products_product_idx on brand_products (product_id);

create table user_brands (
    user_id  bigint not null references app_users (id) on delete cascade,
    brand_id bigint not null references brands (id) on delete cascade,
    primary key (user_id, brand_id)
);

create index user_brands_brand_idx on user_brands (brand_id);

alter table app_users drop constraint app_users_role_chk;
alter table app_users add constraint app_users_role_chk
    check (role in ('OWNER', 'ADMIN', 'MANAGER', 'DEVELOPER', 'TESTER', 'BRAND'));
