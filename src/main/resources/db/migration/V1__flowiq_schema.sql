-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- FLOWIQ starting schema: brands, products, users and menu access (checkpoints), work items with their auto-numbered
-- codes (FT/RQ/BG/CH/ST), the change history of every item and document, and functionality documents with their
-- sections, images and diagrams.
-- Revert: U1__flowiq_schema.sql in this same folder (run by hand by an admin, never by Flyway).

-- ---------------------------------------------------------------- brands and products
create table brands (
    id            bigserial primary key,
    code          varchar(20)  not null unique,
    name          varchar(150) not null,
    contact_name  varchar(120),
    contact_email varchar(150),
    contact_phone varchar(30),
    active        boolean      not null default true,
    created_at    timestamp    not null default now()
);

create table products (
    id          bigserial primary key,
    code        varchar(20)  not null unique,
    name        varchar(150) not null,
    description varchar(1000),
    active      boolean      not null default true,
    created_at  timestamp    not null default now()
);

-- ---------------------------------------------------------------- users and menu access
create table app_users (
    id                   bigserial primary key,
    user_id              varchar(40)  not null unique,
    name                 varchar(120) not null,
    email                varchar(150),
    phone                varchar(30),
    password_hash        varchar(200) not null,
    role                 varchar(20)  not null,
    brand_id             bigint references brands (id),
    active               boolean      not null default true,
    must_change_password boolean      not null default true,
    failed_attempts      integer      not null default 0,
    locked_until         timestamp with time zone,
    password_changed_at  timestamp with time zone,
    created_at           timestamp    not null default now(),
    constraint app_users_role_chk check (role in ('ADMIN', 'MANAGER', 'DEVELOPER', 'TESTER', 'BRAND'))
);

create table menus (
    id          bigserial primary key,
    code        varchar(40)  not null unique,
    name        varchar(100) not null,
    description varchar(400),
    checkpoint  integer      not null unique,
    parent_code varchar(40),
    path        varchar(120),
    icon        varchar(40),
    sort_order  integer      not null
);

create table menu_access (
    id           bigserial primary key,
    subject_type varchar(10) not null,
    subject_key  varchar(40) not null,
    checkpoint   varchar(10) not null,
    constraint menu_access_uq unique (subject_type, subject_key, checkpoint)
);

-- ---------------------------------------------------------------- work items
-- The next number of each item type: FT1, FT2... (row-locked "update ... returning", so two saves never share a number)
create table item_counters (
    item_type varchar(20) primary key,
    prefix    varchar(4)  not null unique,
    last_no   integer     not null default 0
);

insert into item_counters (item_type, prefix, last_no) values
    ('FEATURE', 'FT', 0),
    ('REQUIREMENT', 'RQ', 0),
    ('BUG', 'BG', 0),
    ('RELEASE', 'CH', 0),
    ('STORY', 'ST', 0);

create table work_items (
    id                  bigserial primary key,
    item_type           varchar(20)  not null references item_counters (item_type),
    item_no             integer      not null,
    code                varchar(20)  not null unique,
    header              varchar(250) not null,
    overview            text,
    description         text,
    impacted_areas      text,
    test_cases          text,
    branch_details      text,
    analysis_notes      text,
    product_id          bigint references products (id),
    brand_id            bigint references brands (id),
    feature_id          bigint references work_items (id) on delete set null,
    status              varchar(30)  not null,
    priority            varchar(10)  not null default 'MEDIUM',
    assigned_to_id      bigint references app_users (id),
    created_by_id       bigint       not null references app_users (id),
    created_at          timestamp    not null default now(),
    updated_by          varchar(40),
    updated_at          timestamp,
    expected_start_date date,
    expected_end_date   date,
    expected_effort_pd  numeric(8, 2),
    closed_at           timestamp,
    source              varchar(10)  not null default 'MANUAL',
    version             bigint       not null default 0,
    constraint work_items_type_no_uq unique (item_type, item_no),
    constraint work_items_priority_chk check (priority in ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    constraint work_items_source_chk check (source in ('MANUAL', 'PDF')),
    constraint work_items_dates_chk check (expected_end_date is null or expected_start_date is null
        or expected_end_date >= expected_start_date),
    constraint work_items_effort_chk check (expected_effort_pd is null or expected_effort_pd >= 0)
);

create index work_items_type_idx on work_items (item_type);
create index work_items_status_idx on work_items (status);
create index work_items_product_idx on work_items (product_id);
create index work_items_brand_idx on work_items (brand_id);
create index work_items_assigned_idx on work_items (assigned_to_id);
create index work_items_end_date_idx on work_items (expected_end_date);
create index work_items_created_idx on work_items (created_at);

-- ---------------------------------------------------------------- change history (items, documents, masters)
-- One row per changed field (or one row for a create / delete). No foreign key: the history outlives a deleted item.
create table change_history (
    id          bigserial primary key,
    entity_type varchar(20)  not null,
    entity_id   bigint       not null,
    entity_code varchar(60),
    action      varchar(20)  not null,
    field_name  varchar(60),
    old_value   text,
    new_value   text,
    changed_by  varchar(40)  not null,
    changed_at  timestamp with time zone not null default now()
);

create index change_history_entity_idx on change_history (entity_type, entity_id);
create index change_history_at_idx on change_history (changed_at);

-- ---------------------------------------------------------------- functionality documents
create table documents (
    id            bigserial primary key,
    title         varchar(250) not null,
    product_id    bigint references products (id),
    brand_id      bigint references brands (id),
    work_item_id  bigint references work_items (id) on delete set null,
    version_label varchar(30),
    summary       text,
    source        varchar(10)  not null default 'MANUAL',
    created_by    varchar(40)  not null,
    created_at    timestamp    not null default now(),
    updated_by    varchar(40),
    updated_at    timestamp,
    version       bigint       not null default 0,
    constraint documents_source_chk check (source in ('MANUAL', 'PDF'))
);

create index documents_product_idx on documents (product_id);

create table document_sections (
    id          bigserial primary key,
    document_id bigint       not null references documents (id) on delete cascade,
    sort_order  integer      not null,
    heading     varchar(300) not null,
    content     text,
    created_at  timestamp    not null default now(),
    updated_at  timestamp
);

create index document_sections_doc_idx on document_sections (document_id, sort_order);

-- Images and diagrams: uploaded by hand, or taken out of an imported PDF
create table document_assets (
    id           bigserial primary key,
    document_id  bigint       not null references documents (id) on delete cascade,
    section_id   bigint references document_sections (id) on delete cascade,
    file_name    varchar(250) not null,
    content_type varchar(100) not null,
    size_bytes   bigint       not null,
    caption      varchar(300),
    data         bytea        not null,
    created_by   varchar(40)  not null,
    created_at   timestamp    not null default now()
);

create index document_assets_doc_idx on document_assets (document_id);
create index document_assets_section_idx on document_assets (section_id);
