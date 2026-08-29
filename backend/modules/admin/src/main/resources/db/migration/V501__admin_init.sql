CREATE TABLE admin.admin_users (
    id            uuid                     NOT NULL,
    email         character varying(256)   NOT NULL,
    -- PBKDF2-SHA256, stored as v1.{iterations}.{base64Salt}.{base64Hash}.
    password_hash character varying(512)   NOT NULL,
    -- Matches the .NET enum this was ported from: 1 = Admin, 2 = Editor.
    role          integer                  NOT NULL DEFAULT 1,
    is_active     boolean                  NOT NULL DEFAULT true,
    -- Bumped to revoke every token already issued to this account.
    token_version integer                  NOT NULL DEFAULT 0,
    created_at    timestamp with time zone NOT NULL,
    last_login_at timestamp with time zone,
    CONSTRAINT pk_admin_users PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_admin_users_email ON admin.admin_users (email);
