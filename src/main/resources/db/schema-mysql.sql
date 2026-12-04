-- 月度资产汇总系统 · MySQL 建表脚本
CREATE TABLE IF NOT EXISTS asset_account (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    name       VARCHAR(64)  NOT NULL COMMENT '科目名称',
    category   VARCHAR(32)  NOT NULL COMMENT '分类：BANK/PAY/INVEST/RECEIVABLE/OTHER/LIABILITY/VIRTUAL',
    nature     VARCHAR(16)  NOT NULL COMMENT '性质：ASSET/LIABILITY/VIRTUAL',
    sort_no    INT          NOT NULL DEFAULT 0,
    enabled    TINYINT      NOT NULL DEFAULT 1,
    remark     VARCHAR(255) DEFAULT NULL,
    created_at DATETIME     DEFAULT NULL,
    updated_at DATETIME     DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '资产科目';

CREATE TABLE IF NOT EXISTS asset_month (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    month_key     VARCHAR(7)  NOT NULL COMMENT '月份 yyyy-MM',
    snapshot_date DATE        NOT NULL COMMENT '盘点日期',
    remark        VARCHAR(500) DEFAULT NULL,
    created_at    DATETIME    DEFAULT NULL,
    updated_at    DATETIME    DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_month_key (month_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '月度快照';

CREATE TABLE IF NOT EXISTS asset_record (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    month_id   BIGINT        NOT NULL,
    account_id BIGINT        NOT NULL,
    amount     DECIMAL(18,2) NOT NULL DEFAULT 0.00,
    remark     VARCHAR(255)  DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_record (month_id, account_id),
    KEY idx_record_month (month_id),
    KEY idx_record_account (account_id),
    CONSTRAINT fk_record_month FOREIGN KEY (month_id) REFERENCES asset_month (id) ON DELETE CASCADE,
    CONSTRAINT fk_record_account FOREIGN KEY (account_id) REFERENCES asset_account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '月度明细余额';

CREATE TABLE IF NOT EXISTS app_user (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    username             VARCHAR(64)  NOT NULL COMMENT '登录名',
    password_hash        VARCHAR(72)  NOT NULL COMMENT 'bcrypt 哈希',
    display_name         VARCHAR(64)  DEFAULT NULL,
    enabled              TINYINT      NOT NULL DEFAULT 1,
    must_change_password TINYINT      NOT NULL DEFAULT 0,
    last_login_at        DATETIME     DEFAULT NULL,
    last_login_ip        VARCHAR(64)  DEFAULT NULL,
    created_at           DATETIME     DEFAULT NULL,
    updated_at           DATETIME     DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '登录账号';
