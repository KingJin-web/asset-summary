-- 月度资产汇总系统 · SQLite 建表脚本
-- 金额统一用 NUMERIC 存储，读取时按两位小数处理

CREATE TABLE IF NOT EXISTS asset_account (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT    NOT NULL,
    category    TEXT    NOT NULL,
    nature      TEXT    NOT NULL,
    sort_no     INTEGER NOT NULL DEFAULT 0,
    enabled     INTEGER NOT NULL DEFAULT 1,
    remark      TEXT,
    created_at  TEXT,
    updated_at  TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_account_name ON asset_account(name);

CREATE TABLE IF NOT EXISTS asset_month (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    month_key     TEXT NOT NULL,
    snapshot_date TEXT NOT NULL,
    remark        TEXT,
    created_at    TEXT,
    updated_at    TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_month_key ON asset_month(month_key);

CREATE TABLE IF NOT EXISTS asset_record (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    month_id   INTEGER NOT NULL,
    account_id INTEGER NOT NULL,
    amount     NUMERIC NOT NULL DEFAULT 0,
    remark     TEXT,
    FOREIGN KEY (month_id) REFERENCES asset_month(id) ON DELETE CASCADE,
    FOREIGN KEY (account_id) REFERENCES asset_account(id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_record ON asset_record(month_id, account_id);
CREATE INDEX IF NOT EXISTS idx_record_month ON asset_record(month_id);
-- 科目列表统计 used_months 时按 account_id 聚合，必须单独建索引
CREATE INDEX IF NOT EXISTS idx_record_account ON asset_record(account_id);

-- 登录账号：密码只存 bcrypt 哈希，永不明文落库
-- 首次启动若无记录，由 AuthService 自动创建管理员并打印初始密码
CREATE TABLE IF NOT EXISTS app_user (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    username             TEXT    NOT NULL,
    password_hash        TEXT    NOT NULL,
    display_name         TEXT,
    enabled              INTEGER NOT NULL DEFAULT 1,
    must_change_password INTEGER NOT NULL DEFAULT 0,
    last_login_at        TEXT,
    last_login_ip        TEXT,
    created_at           TEXT,
    updated_at           TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_app_user_username ON app_user(username);
