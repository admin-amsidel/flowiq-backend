-- Copyright (c) 2026 IANEL Technologies. All rights reserved.
--
-- Comments and files on work items.
--   item_comments:    updates on an item, each with its date and author; a comment made with a status change keeps
--                     the change (status_from -> status_to). Closing an item (Resolved / Cancelled / Rejected) needs one.
--   item_attachments: proof, screenshots, architecture... (PDF, Word, Excel, PowerPoint, images, CSV, text, ZIP),
--                     on the item or on one of its comments. Kept in the database.
-- Both go with their item when an admin deletes it; the change history keeps the record of them.
-- Revert: U3__item_comments_attachments.sql in this same folder (run by hand by an admin, never by Flyway).

create table item_comments (
    id              bigserial primary key,
    item_id         bigint       not null references work_items (id) on delete cascade,
    body            text         not null,
    status_from     varchar(30),
    status_to       varchar(30),
    created_by      varchar(40)  not null,
    created_by_name varchar(120) not null,
    created_at      timestamp    not null default now()
);

create index item_comments_item_idx on item_comments (item_id, created_at);

create table item_attachments (
    id               bigserial primary key,
    item_id          bigint       not null references work_items (id) on delete cascade,
    comment_id       bigint references item_comments (id) on delete set null,
    file_name        varchar(250) not null,
    content_type     varchar(150) not null,
    size_bytes       bigint       not null,
    description      varchar(300),
    data             bytea        not null,
    uploaded_by      varchar(40)  not null,
    uploaded_by_name varchar(120) not null,
    uploaded_at      timestamp    not null default now()
);

create index item_attachments_item_idx on item_attachments (item_id);
create index item_attachments_comment_idx on item_attachments (comment_id);
