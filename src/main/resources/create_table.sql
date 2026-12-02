DROP TABLE IF EXISTS users;

CREATE TABLE users (
                       id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
                       username      VARCHAR(32)  NOT NULL COMMENT '用户名（登录名，唯一）',
                       password_hash VARCHAR(60)  NOT NULL COMMENT 'BCrypt 密码哈希',
                       nickname      VARCHAR(32)  NOT NULL COMMENT '昵称',
                       email         VARCHAR(128)          DEFAULT NULL COMMENT '邮箱（可选，唯一）',
                       avatar        VARCHAR(32)  NOT NULL DEFAULT 'default' COMMENT '头像占位（颜色/emoji）',
                       bio           VARCHAR(255)          DEFAULT NULL COMMENT '个人简介',
                       created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
                       updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                       is_deleted    TINYINT      NOT NULL DEFAULT 0,
                       PRIMARY KEY (id),
                       UNIQUE KEY uk_username (username),
                       UNIQUE KEY uk_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';