DROP TABLE IF EXISTS users;

-- 对应的domain类要是单数, 是User而不是Users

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

DROP TABLE IF EXISTS products;

-- domain类是单数
CREATE TABLE products (
                          id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '商品ID',
                          seller_id    BIGINT UNSIGNED NOT NULL COMMENT '卖家用户ID',
                          title        VARCHAR(128)  NOT NULL COMMENT '标题',
                          artist       VARCHAR(64)   NOT NULL COMMENT '艺术家/歌手',
                          genre        VARCHAR(32)   NOT NULL COMMENT '流派',
                          release_year SMALLINT UNSIGNED NOT NULL COMMENT '发行年份',
                          price        DECIMAL(10,2) NOT NULL COMMENT '售价',
                          stock        INT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '库存数量',
                          cond         VARCHAR(32)   NOT NULL COMMENT '成色',
                          cover        VARCHAR(255)           DEFAULT NULL COMMENT '封面图 URL',
                          description  VARCHAR(1000)          DEFAULT NULL COMMENT '简介',
                          sales        INT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '累计销量',
                          status       VARCHAR(16)   NOT NULL DEFAULT 'ON_SALE' COMMENT '商品状态',
                          created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                          updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
                              ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                          PRIMARY KEY (id),
                          is_deleted    TINYINT      NOT NULL DEFAULT 0,
                          KEY idx_seller_status (seller_id, status),
                          KEY idx_genre (genre),
                          KEY idx_price (price),
                          KEY idx_release_year (release_year),
                          KEY idx_artist (artist),
                          CONSTRAINT chk_products_price  CHECK (price >= 0),
                          CONSTRAINT chk_products_stock  CHECK (stock >= 0),
                          CONSTRAINT chk_products_sales  CHECK (sales >= 0),
                          CONSTRAINT chk_products_cond   CHECK (cond IN ('NEW','LIKE_NEW','LIGHTLY_USED','HEAVILY_USED')),
                          CONSTRAINT chk_products_status CHECK (status IN ('ON_SALE','OFF_SHELF'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商品表';

DROP TABLE IF EXISTS cart_items;
-- domain单数
CREATE TABLE cart_items (
                            id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '条目ID',
                            user_id     BIGINT UNSIGNED NOT NULL COMMENT '买家用户ID',
                            product_id  BIGINT UNSIGNED NOT NULL COMMENT '商品ID',
                            quantity    INT UNSIGNED  NOT NULL DEFAULT 1 COMMENT '数量',
                            created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                            updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
                                ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                            is_deleted    TINYINT      NOT NULL DEFAULT 0,
                            PRIMARY KEY (id),
                            UNIQUE KEY uk_user_product (user_id, product_id),
                            KEY idx_product (product_id),
                            CONSTRAINT chk_cart_quantity CHECK (quantity >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='购物车条目表';

DROP TABLE IF EXISTS orders;
-- domain 单数
CREATE TABLE orders (
                        id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '订单内部ID',
                        order_no     VARCHAR(32)   NOT NULL COMMENT '订单号（业务唯一）',
                        buyer_id     BIGINT UNSIGNED NOT NULL COMMENT '买家用户ID',
                        seller_id    BIGINT UNSIGNED NOT NULL COMMENT '卖家用户ID',
                        total_amount DECIMAL(10,2) NOT NULL COMMENT '订单总金额',
                        status       VARCHAR(24)   NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT '订单状态',
                        address      VARCHAR(255)  NOT NULL COMMENT '收货地址字符串',
                        created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下单时间',
                        updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
                            ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                        is_deleted    TINYINT      NOT NULL DEFAULT 0,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_order_no (order_no),
                        KEY idx_buyer_status (buyer_id, status),
                        KEY idx_seller_status (seller_id, status),
                        CONSTRAINT chk_orders_amount CHECK (total_amount >= 0),
                        CONSTRAINT chk_orders_status CHECK (status IN ('PENDING_PAYMENT','PAID','SHIPPED','COMPLETED','CANCELED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单主表';


DROP TABLE IF EXISTS order_items;

-- domain 单数
CREATE TABLE order_items (
                             id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '明细ID',
                             order_id   BIGINT UNSIGNED NOT NULL COMMENT '所属订单ID',
                             product_id BIGINT UNSIGNED NOT NULL COMMENT '商品ID（关联）',
                             title      VARCHAR(128)  NOT NULL COMMENT '商品标题快照',
                             artist     VARCHAR(64)   NOT NULL COMMENT '艺术家快照',
                             price      DECIMAL(10,2) NOT NULL COMMENT '成交单价快照',
                             quantity   INT UNSIGNED  NOT NULL COMMENT '购买数量',
                             subtotal   DECIMAL(10,2) NOT NULL COMMENT '小计 = price * quantity',
                             created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                             is_deleted    TINYINT      NOT NULL DEFAULT 0,
                             PRIMARY KEY (id),
                             KEY idx_order (order_id),
                             KEY idx_product (product_id),
                             CONSTRAINT chk_order_items_price     CHECK (price >= 0),
                             CONSTRAINT chk_order_items_quantity  CHECK (quantity >= 1),
                             CONSTRAINT chk_order_items_subtotal  CHECK (subtotal >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单明细表（商品快照）';

DROP TABLE IF EXISTS order_log;

-- domain 单数
CREATE TABLE order_log (
                           id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '日志ID',
                           order_id    BIGINT UNSIGNED NOT NULL COMMENT '订单ID',
                           from_status VARCHAR(24)   NOT NULL COMMENT '变更前状态',
                           to_status   VARCHAR(24)   NOT NULL COMMENT '变更后状态',
                           operator    VARCHAR(32)   NOT NULL COMMENT '操作者（buyer/seller/system）',
                           created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '变更时间',
                           is_deleted    TINYINT      NOT NULL DEFAULT 0,
                           PRIMARY KEY (id),
                           KEY idx_order_log_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单状态流转审计日志（触发器写入）';

-- 订单状态流转审计日志触发器：orders 表 status 发生变化时，自动写入 order_log。
-- 操作者（operator）由应用在改动 status 前，于同一连接/事务内设置会话变量 @order_operator
-- （取值 'buyer' / 'seller' / 'system'）；触发器读取之，未设置则记为 'unknown'。
-- 注意：为兼容 Spring SQL init / JDBC（不支持 DELIMITER 与 BEGIN...END），此处写成单语句触发器。
DROP TRIGGER IF EXISTS trg_orders_status_log;
CREATE TRIGGER trg_orders_status_log
    AFTER UPDATE ON orders
    FOR EACH ROW
    INSERT INTO order_log (order_id, from_status, to_status, operator)
    SELECT NEW.id, OLD.status, NEW.status, IFNULL(@order_operator, 'unknown')
    FROM DUAL
    WHERE OLD.status <> NEW.status;

DROP TABLE IF EXISTS order_timeout_outbox;

-- 本地消息表（Transactional Outbox）：下单事务内与订单原子写入，由 OrderTimeoutMessageRelay
-- 投递到 RabbitMQ 延迟队列（死信队列 + per-message TTL），publisher confirm 后置 SENT。
CREATE TABLE order_timeout_outbox (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '消息ID',
    order_id    BIGINT UNSIGNED NOT NULL COMMENT '待取消订单ID',
    deliver_at  DATETIME       NOT NULL COMMENT '目标投递时间（= 订单支付截止时间 payDeadline）',
    status      VARCHAR(16)    NOT NULL DEFAULT 'PENDING' COMMENT '投递状态 PENDING/SENT',
    retry_count INT UNSIGNED   NOT NULL DEFAULT 0 COMMENT '投递重试次数',
    created_at  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted  TINYINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_order (order_id),
    KEY idx_outbox_status_deliver (status, deliver_at),
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING','SENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单超时取消本地消息表（Outbox）';