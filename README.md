# 二手 CD 交易平台 · API 接口文档

> 本文档是对 `prompt.md`（第一版 API 设计稿）的**修订与落地版**，以当前代码实际实现为准。
> 相比旧稿存在多处实质变更（Base URL、会话有效期、库存模型、购物车接口等），
> 详见文末「[与旧版 prompt.md 的主要差异](#8-与旧版-promptmd-的主要差异)」。

- **协议**：HTTP/HTTPS，REST 风格
- **数据格式**：`application/json; charset=utf-8`
- **技术栈**：Java 17 · Spring Boot 4.2.0 · MyBatis-Plus 3.5.18 · Spring Data Redis · MySQL · BCrypt · Spring AMQP 4.2.0（RabbitMQ，订单超时消息）· Spring AI 2.1.0 + DeepSeek（自然语言搜索）
- **认证**：Session + Cookie（服务端 `HttpSession`，前端 `fetch` 需 `credentials: 'include'`）

---

## 1. 基础约定

### 1.1 Base URL 与路径

| 项        | 约定                                                                 |
| --------- | -------------------------------------------------------------------- |
| 服务地址  | `http://localhost:8080`（Spring Boot 默认端口，`application.yaml` 未覆盖） |
| Base URL  | 根路径 `/`（**当前未配置** `context-path` 或 `/api/v1` 前缀）        |

> ⚠️ 设计稿（`CLAUDE.md` §1.1）约定 Base URL 为 `/api/v1`，但代码中**尚未落地**。
> 本文所有路径均以根路径 `/` 为准；若后续加上 `/api/v1` 前缀，前端需同步调整。

字段命名：JSON 统一 **camelCase**（`releaseYear`、`totalAmount`）；数据库为 snake_case（`release_year`、`total_amount`），
由 MyBatis 自动映射解耦。

### 1.2 统一响应封装 `Response<T>`

所有接口统一返回：

```json
{
  "code": 0,
  "message": "ok",
  "data": { }
}
```

| 字段      | 类型                  | 说明                                        |
| --------- | --------------------- | ------------------------------------------- |
| `code`    | int                   | 业务码，`0` 成功，非 `0` 失败（见 §6）      |
| `message` | string                | 提示信息（成功为 `ok`，失败为中文原因）     |
| `data`    | object / array / null | 载荷；失败时为 `null`                       |

> HTTP 状态码与业务码并用：业务异常时 HTTP 状态码 = `code / 100`（如 `40100 → 401`、`40904 → 409`）。
> 前端约定：`code === 0` 判定成功；`40100` 跳登录页；其余直接展示 `message`。

### 1.3 分页约定

| 查询参数   | 类型 | 默认 | 说明                   |
| ---------- | ---- | ---- | ---------------------- |
| `page`     | int  | 1    | 页码，从 1 开始        |
| `pageSize` | int  | 12   | 每页条数，被钳制到 [1, 24] |

分页响应统一为 `PageResult<T>`：

```json
{
  "list": [ ],
  "total": 123,
  "page": 1,
  "pageSize": 12
}
```

### 1.4 时间与金额

| 项   | 约定                                                                                     |
| ---- | ---------------------------------------------------------------------------------------- |
| 金额 | **字符串**形式（如 `"59.00"`），后端 `BigDecimal` 收发，避免前端浮点误差               |
| 时间 | ⚠️ 实现中实体使用 `java.util.Date`，且未配置 Jackson 日期格式，**默认序列化为毫秒时间戳** |

> 设计稿约定时间为 ISO 8601 字符串，但当前实现为 `java.util.Date` 且无 `@JsonFormat` / `spring.jackson` 配置，
> 因此 `createdAt`、`updatedAt`、`payDeadline` 等字段默认输出为**毫秒时间戳（number）**。
> 如需 ISO 8601，需补充 `spring.jackson.serialization.write-dates-as-timestamps=false` 或字段级 `@JsonFormat`。

### 1.5 枚举取值

| 维度       | 取值                                                            |
| ---------- | --------------------------------------------------------------- |
| 商品状态   | `ON_SALE`（在售）/ `OFF_SHELF`（下架）                          |
| 商品成色   | `NEW` / `LIKE_NEW` / `LIGHTLY_USED` / `HEAVILY_USED`           |
| 商品流派   | 开放分类，存英文码（前端负责「中文标签 ↔ 英文码」映射），如 `CLASSICAL`/`ROCK`/`JAZZ`/`POP` |
| 订单状态   | `PENDING_PAYMENT` / `PAID` / `SHIPPED` / `COMPLETED` / `CANCELED` |

---

## 2. 认证与会话

- **登录**：校验通过后 `HttpSession` 写入 `userId`（`BigInteger`）与 `loginTime`；前端靠 Cookie `JSESSIONID` 保持会话。
- **会话有效期**：**7 天滑动过期**。`SessionExpireInterceptor` 在每次请求时刷新 `loginTime`，超过 7 天未访问则使 session 失效。
- **鉴权**：`AuthInterceptor` 拦截标注了 `@RequireLogin` 的方法/类，未登录抛 `40100`。
- **密码安全**：BCrypt 加盐哈希存储（`users.password_hash`），接口层永不接收/返回哈希。
- **登录失败限流（Redis）**：对 `login:fail:{username}` 计数，**15 分钟内失败 5 次**返回 `40102`；成功登录后清零。

---

## 3. 接口清单

> 全部接口均以根路径 `/` 为前缀（见 §1.1）。「归属」列说明接口是否要求资源属于当前用户。

| #  | 方法   | 路径                     | 说明                        | 鉴权          |
| -- | ------ | ------------------------ | --------------------------- | ------------- |
| 1  | POST   | `/auth/register`         | 注册                        | 公开          |
| 2  | POST   | `/auth/login`            | 登录                        | 公开          |
| 3  | POST   | `/auth/logout`           | 登出                        | 无需登录（幂等） |
| 4  | GET    | `/auth/me`               | 当前登录用户信息（含 email）| 登录          |
| 5  | GET    | `/users/{id}`            | 用户公开主页                | 公开          |
| 6  | GET    | `/users/{id}/products`   | 某用户商品列表              | 公开          |
| 7  | PUT    | `/users/me`              | 编辑本人资料                | 登录          |
| 8  | GET    | `/products`              | 商品列表（搜索/筛选/排序）  | 公开          |
| 9  | GET    | `/products/{id}`         | 商品详情                    | 公开（下架仅卖家） |
| 10 | POST   | `/products`              | 发布商品                    | 登录          |
| 11 | PUT    | `/products/{id}`         | 编辑商品（全量）            | 登录 + 归属   |
| 12 | PATCH  | `/products/{id}/status`  | 上架 / 下架                 | 登录 + 归属   |
| 13 | POST   | `/products/search`       | 自然语言搜索（AI）          | 公开          |
| 14 | POST   | `/orders`                | 结算下单（按卖家拆单）      | 登录          |
| 15 | GET    | `/orders`                | 订单列表（买家/卖家视角）   | 登录          |
| 16 | GET    | `/orders/{id}`           | 订单详情                    | 登录 + 归属   |
| 17 | POST   | `/orders/{id}/pay`       | 模拟支付                    | 登录 + 买家   |
| 18 | POST   | `/orders/{id}/ship`      | 卖家发货                    | 登录 + 卖家   |
| 19 | POST   | `/orders/{id}/confirm`   | 买家确认收货                | 登录 + 买家   |
| 20 | POST   | `/orders/{id}/cancel`    | 取消订单                    | 登录 + 买家   |
| —  | GET    | `/health`                | 健康检查                    | 公开          |
| —  | GET    | `/panic`                 | 异常处理测试（返回 `40000`）| 公开          |

> ⚠️ **购物车接口未实现**：`cart_items` 表与 `CartItemService` 已存在，但**没有**对应的 `CartController`，
> 即 `GET /cart`、`POST /cart/items`、`PUT /cart/items/{id}`、`DELETE /cart/items/{id}` 均未暴露。
> 下单（`POST /orders`）会读取当前用户 `cart_items` 数据，但尚无 HTTP 入口可写入购物车。

---

## 4. 接口详情

### 4.1 认证 `/auth`

#### `POST /auth/register` 注册

请求体：

| 字段       | 类型   | 必填 | 说明                                       |
| ---------- | ------ | ---- | ------------------------------------------ |
| `username` | string | 是   | 登录名，唯一，长度 1–32                    |
| `password` | string | 是   | 明文密码，长度 6–72，后端 BCrypt 哈希存储  |
| `nickname` | string | 是   | 昵称，长度 1–32                            |
| `email`    | string | 否   | 邮箱，唯一，长度 ≤ 128，需符合邮箱格式     |

```json
{ "username": "alice", "password": "123456", "nickname": "爱丽丝", "email": "alice@example.com" }
```

响应 `data`（`UserVO`，**不含 email**）：

```json
{
  "id": 1, "username": "alice", "nickname": "爱丽丝",
  "avatar": "default", "bio": null, "createdAt": 1764208800000
}
```

> 说明：注册**不会**自动登录（不写 session），需另行调用 `/auth/login`。
> 错误：`40001` 参数校验失败；`40901` 用户名或邮箱已存在。

#### `POST /auth/login` 登录

请求体：

```json
{ "username": "alice", "password": "123456" }
```

响应 `data`：`UserVO`（同注册，不含 email）。登录成功后写入 session。
错误：`40001` 参数缺失；`40101` 用户名或密码错误；`40102` 连续失败次数过多已锁定。

#### `POST /auth/logout` 登出

无请求体，无登录要求（幂等）。响应 `data = null`，服务端销毁当前 session。

#### `GET /auth/me` 当前用户

无参数。响应 `data` 为 `SelfVO`（在 `UserVO` 基础上**增加 `email`**）。未登录返回 `40100`。

```json
{
  "id": 1, "username": "alice", "nickname": "爱丽丝", "email": "alice@example.com",
  "avatar": "default", "bio": null, "createdAt": 1764208800000
}
```

### 4.2 个人主页 `/users`

#### `GET /users/{id}` 公开主页

响应 `data` 为 `UserVO`（不含 email/passwordHash）。用户不存在返回 `40400`。

#### `GET /users/{id}/products` 用户商品列表

复用分页参数（§1.3），响应 `data` 为 `PageResult<ProductVO>`。

> 本人（当前登录用户）查看自己：返回**全部**商品（含 `OFF_SHELF`，在售优先）；
> 他人或游客：仅返回 `ON_SALE`。被查看用户不存在返回 `40400`。

#### `PUT /users/me` 编辑本人资料

请求体：

| 字段       | 类型   | 必填 | 说明                                             |
| ---------- | ------ | ---- | ------------------------------------------------ |
| `nickname` | string | 是   | 昵称，长度 1–32                                  |
| `bio`      | string | 否   | 简介，长度 ≤ 255；空串视为清空（置 null）        |
| `avatar`   | string | 否   | 头像占位（颜色 hex / emoji），长度 ≤ 32          |

响应 `data`：更新后的 `SelfVO`（**含 email**）。仅修改昵称/简介/头像，其余字段不可改。

### 4.3 商品 `/products`

#### `GET /products` 商品列表

查询参数（全部可选）：

| 参数                    | 类型   | 说明                                                         |
| ----------------------- | ------ | ------------------------------------------------------------ |
| `keyword`               | string | 关键词，标题/艺术家模糊匹配（LIKE）                          |
| `genre`                 | string | 流派（英文码，开放分类）                                     |
| `minPrice` / `maxPrice` | string | 价格区间（字符串，单位元）                                   |
| `minYear` / `maxYear`   | int    | 发行年份区间                                                 |
| `sort`                  | string | `latest`(默认) / `price_asc` / `price_desc` / `sales_desc` / `year_desc` / `year_asc` |
| `page` / `pageSize`     | int    | 分页（§1.3）                                                 |

响应 `data` 为 `PageResult<ProductVO>`。**仅返回 `ON_SALE`** 商品（缺货 `stock=0` 也照常返回）。
商品列表/详情使用 Redis 读缓存（Cache-Aside，见 §7.4）。

`ProductVO`：

```json
{
  "id": 1, "title": "贝多芬第九交响曲", "artist": "柏林爱乐",
  "genre": "CLASSICAL", "releaseYear": 1990, "price": "59.00",
  "cond": "LIKE_NEW", "cover": "https://...", "stock": 2, "sales": 3, "status": "ON_SALE",
  "seller": { "id": 1, "nickname": "爱丽丝", "avatar": "#2b6cb0" }
}
```

#### `POST /products/search` 自然语言搜索（AI）

把用户的一句话（如「找一张 90 年代古典乐 CD，100 元以内，越新越好」）解析成结构化筛选条件，再复用 `GET /products` 的搜索逻辑返回结果。

请求体（`NaturalSearchRequest`）：

| 字段       | 类型   | 必填 | 说明                   |
| ---------- | ------ | ---- | ---------------------- |
| `query`    | string | 是   | 自然语言搜索词（非空） |
| `page`     | int    | 否   | 页码，缺省 1           |
| `pageSize` | int    | 否   | 每页条数，缺省 12      |

响应 `data`（`NaturalSearchResult`）：

```json
{
  "intent": {
    "keyword": null, "genre": "CLASSICAL", "minPrice": null, "maxPrice": 100,
    "minYear": 1990, "maxYear": 1999, "sort": "year_desc"
  },
  "page": { "list": [ "..." ], "total": 3, "page": 1, "pageSize": 12 }
}
```

- `intent`：LLM（DeepSeek）解析出的结构化筛选条件，字段与 `GET /products` 查询参数一一对应（未提及为 `null`）；`minPrice`/`maxPrice` 为数字。供前端展示「我理解你想找什么」及联调排查。
- `page`：搜索结果，复用 `PageResult<ProductVO>`（仅 `ON_SALE`）。

> 实现原理：LLM 只做「翻译」——把自然语言转成 JSON 筛选条件，**不直接检索**；真正的搜索仍走 `ProductService.list`，因此自动命中已有的缓存、筛选、分页与 `ON_SALE` 过滤。
> 降级兜底：LLM 调用失败或返回非法 JSON 时，把整句当 `keyword` 做关键词搜索，不阻塞主链路。
> 依赖：`DEEPSEEK_API_KEY` 环境变量（Spring AI 2.1.0 + DeepSeek，走 OpenAI 兼容协议）；未配置 key 时自动降级为关键词搜索。


#### `GET /products/{id}` 商品详情

响应 `data` 为 `ProductDetailVO`（= `ProductVO` + `description` 字段）。

> 已下架（`OFF_SHELF`）商品：仅卖家本人可见，其余请求返回 `40401`。

#### `POST /products` 发布商品

请求体（`ProductRequest`）：

| 字段          | 类型   | 必填 | 说明                                                 |
| ------------- | ------ | ---- | ---------------------------------------------------- |
| `title`       | string | 是   | 标题，长度 1–128                                     |
| `artist`      | string | 是   | 艺术家，长度 1–64                                    |
| `genre`       | string | 是   | 流派（开放，英文码），长度 ≤ 32                      |
| `releaseYear` | int    | 是   | 发行年份，范围 1900–2100                             |
| `price`       | string | 是   | 售价，≥ 0，最多两位小数，上限 99999999.99            |
| `stock`       | int    | 是   | 库存，≥ 1                                            |
| `cond`        | string | 是   | 成色：`NEW`/`LIKE_NEW`/`LIGHTLY_USED`/`HEAVILY_USED` |
| `cover`       | string | 否   | 封面图 URL，长度 ≤ 255                               |
| `description` | string | 否   | 简介，长度 ≤ 1000                                    |

响应 `data`：创建后的 `ProductDetailVO`（`seller` = 当前用户，`status = ON_SALE`，`sales = 0`）。

#### `PUT /products/{id}` 编辑商品（全量更新）

请求体同「发布商品」。仅本人商品可编辑，否则 `40301`。
`status` / `sales` / `sellerId` 不可经此接口修改。

#### `PATCH /products/{id}/status` 上架 / 下架

请求体：`{ "status": "ON_SALE" | "OFF_SHELF" }`（`ProductStatusRequest`）。

响应 `data`：更新后的 `ProductDetailVO`。仅本人商品可操作，否则 `40301`；状态取值非法返回 `40001`。



### 4.3 购物车

#### `GET /cart` 查看购物车

响应 `data`（`CartVO`）：

```json
{
  "items": [
    {
      "id": 1, "productId": 1, "title": "贝多芬第九交响曲", "artist": "柏林爱乐",
      "cover": "https://...", "price": "59.00", "quantity": 2,
      "stock": 2, "subtotal": "118.00"
    }
  ],
  "totalQuantity": 2,
  "totalAmount": "118.00"
}
```

#### `POST /cart/items` 加入购物车

请求体：`{ "productId": 1, "quantity": 2 }`

响应 `data`：加购后的完整 `CartVO`。

> 业务规则：同一用户对同一商品仅一条记录（`UNIQUE(user_id, product_id)`），重复加购数量**合并**；合并后数量超库存则 `40902` 拦截。

#### `PUT /cart/items/{id}` 修改数量

请求体：`{ "quantity": 3 }`（≥ 1，且 ≤ 当前库存）。

响应 `data`：更新后的 `CartVO`。

#### `DELETE /cart/items/{id}` 删除条目

无请求体。响应 `data = null`（删除后其余条目仍在）。



### 4.4 订单 `/orders`

#### `POST /orders` 

请求体（`OrderCreateRequest`）：

| 字段      | 类型   | 必填 | 说明                       |
| --------- | ------ | ---- | -------------------------- |
| `address` | string | 是   | 收货地址，长度 1–255       |

响应 `data`（`OrderCreateResultVO`）：

```json
{
  "orders": [
    { "id": 1, "orderNo": "20261203130000A1B2C3", "buyerId": 2, "sellerId": 1,
      "status": "PENDING_PAYMENT", "totalAmount": "118.00", "address": "北京市海淀区...",
      "createdAt": 1764208800000, "payDeadline": 1764209400000 }
  ],
  "count": 2
}
```

业务规则：

- 读取当前用户购物车，按 `seller_id` 分组，**每个卖家生成一张订单**；明细做商品快照。
- 初始状态 `PENDING_PAYMENT`；**下单即预扣库存**（条件更新 `stock >= 数量 AND status='ON_SALE'`，防并发超卖）。
- 任一明细库存不足/商品下架/已删除 → 返回 `40902`，整个事务回滚（不创建订单）。
- 创建成功后清空对应购物车条目；`payDeadline = createdAt + 10 分钟`，超时未支付将自动取消并回补库存（§7.2）。
- 错误：`40001` 地址非法；`40904` 购物车为空。

#### `GET /orders` 订单列表

查询参数：

| 参数                | 类型   | 说明                                                         |
| ------------------- | ------ | ------------------------------------------------------------ |
| `role`              | string | `buyer`(默认，我买到的) / `seller`(我卖出的)                 |
| `status`            | string | 订单状态过滤：`PENDING_PAYMENT`/`PAID`/`SHIPPED`/`COMPLETED`/`CANCELED` |
| `page` / `pageSize` | int    | 分页                                                         |

响应 `data`：`PageResult<OrderVO>`。`role` / `status` 取值非法返回 `40001`。

#### `GET /orders/{id}` 订单详情

响应 `data` 为 `OrderDetailVO`：

```json
{
  "id": 1, "orderNo": "20261203130000A1B2C3",
  "buyer": { "id": 2, "nickname": "鲍勃", "avatar": "default" },
  "seller": { "id": 1, "nickname": "爱丽丝", "avatar": "#2b6cb0" },
  "status": "PENDING_PAYMENT", "totalAmount": "118.00",
  "address": "北京市海淀区...", "createdAt": 1764208800000, "payDeadline": 1764209400000,
  "items": [
    { "id": 1, "productId": 1, "title": "贝多芬第九交响曲", "artist": "柏林爱乐",
      "price": "59.00", "quantity": 2, "subtotal": "118.00" }
  ]
}
```

> 仅订单买家或卖家可见，否则 `40302`。明细为下单时快照，不回查商品现值。

#### `POST /orders/{id}/pay` 模拟支付

无请求体。仅买家（否则 `40302`）；仅 `PENDING_PAYMENT` 可支付（否则 `40903`）。
状态 `PENDING_PAYMENT → PAID`，**累计销量**（不扣库存，库存已在下单时预扣）。
响应 `data`：更新后的 `OrderDetailVO`。

#### `POST /orders/{id}/ship` 卖家发货

无请求体。仅卖家（否则 `40302`）；仅 `PAID` 可发货（否则 `40903`）。
状态 `PAID → SHIPPED`。响应 `data`：`OrderDetailVO`。

#### `POST /orders/{id}/confirm` 买家确认收货

无请求体。仅买家（否则 `40302`）；仅 `SHIPPED` 可确认（否则 `40903`）。
状态 `SHIPPED → COMPLETED`。响应 `data`：`OrderDetailVO`。

#### `POST /orders/{id}/cancel` 取消订单

无请求体。仅买家（否则 `40302`）；仅 `PENDING_PAYMENT` 可取消（否则 `40903`）。
状态 `PENDING_PAYMENT → CANCELED`，并**回补下单时预扣的库存**。响应 `data`：`OrderDetailVO`。

---

## 5. 数据模型与视图对象（VO / DTO）

### 5.1 请求体（DTO）

| 名称                 | 对应接口                        | 字段                                                           |
| -------------------- | ------------------------------- | -------------------------------------------------------------- |
| `RegisterRequest`    | `POST /auth/register`           | `username`、`password`、`nickname`、`email`                    |
| `LoginRequest`       | `POST /auth/login`              | `username`、`password`                                         |
| `UpdateProfileRequest` | `PUT /users/me`               | `nickname`、`bio`、`avatar`                                    |
| `ProductRequest`     | `POST /products` / `PUT /products/{id}` | `title`、`artist`、`genre`、`releaseYear`、`price`、`stock`、`cond`、`cover`、`description` |
| `ProductStatusRequest` | `PATCH /products/{id}/status` | `status`                                                       |
| `NaturalSearchRequest` | `POST /products/search`        | `query`、`page`、`pageSize`                                    |
| `OrderCreateRequest` | `POST /orders`                  | `address`                                                      |

### 5.2 响应体（VO）

| 名称                  | 字段                                                                                         |
| --------------------- | -------------------------------------------------------------------------------------------- |
| `UserVO`              | `id`、`username`、`nickname`、`avatar`、`bio`、`createdAt`（公开，无 email）                |
| `SelfVO`              | `UserVO` + `email`（本人，`/auth/me`、`PUT /users/me`）                                       |
| `SellerVO`            | `id`、`nickname`、`avatar`（商品/订单中内嵌的轻量用户摘要）                                   |
| `ProductVO`           | `id`、`title`、`artist`、`genre`、`releaseYear`、`price`(str)、`cond`、`cover`、`stock`、`sales`、`status`、`seller`(SellerVO) |
| `ProductDetailVO`     | `ProductVO` + `description`                                                                  |
| `OrderVO`             | `id`、`orderNo`、`buyerId`、`sellerId`、`status`、`totalAmount`(str)、`address`、`createdAt`、`payDeadline` |
| `OrderDetailVO`       | `id`、`orderNo`、`buyer`(SellerVO)、`seller`(SellerVO)、`status`、`totalAmount`(str)、`address`、`createdAt`、`payDeadline`、`items`(OrderItemVO[]) |
| `OrderItemVO`         | `id`、`productId`、`title`、`artist`、`price`(str)、`quantity`、`subtotal`(str)             |
| `OrderCreateResultVO` | `orders`(OrderVO[])、`count`                                                                 |
| `SearchIntent`        | `keyword`、`genre`、`minPrice`、`maxPrice`、`minYear`、`maxYear`、`sort`（自然语言搜索解析出的筛选条件） |
| `NaturalSearchResult` | `intent`(SearchIntent)、`page`(PageResult&lt;ProductVO&gt;)                                  |
| `PageResult<T>`       | `list`、`total`、`page`、`pageSize`                                                           |

---

## 6. 错误码

`code` 为 5 位，首位对应 HTTP 语义；业务异常时 HTTP 状态码 = `code / 100`。

| code    | HTTP | 含义                   | 触发场景                                      |
| ------- | ---- | ---------------------- | --------------------------------------------- |
| `0`     | 200  | 成功                   | 正常返回                                      |
| `40001` | 400  | 参数错误 / 校验失败    | 字段缺失、格式非法、长度超限、枚举取值非法    |
| `40002` | 400  | 请求体格式错误         | JSON 解析失败                                 |
| `40100` | 401  | 未登录或会话已过期     | 访问需登录接口但无有效 session                |
| `40101` | 401  | 用户名或密码错误       | 登录校验失败                                  |
| `40102` | 401  | 账号已锁定             | 15 分钟内连续失败 5 次（Redis 计数）          |
| `40301` | 403  | 无权操作该商品         | 编辑/上下架非本人商品                         |
| `40302` | 403  | 无权操作该订单         | 非订单买家/卖家操作订单                       |
| `40400` | 404  | 资源不存在             | 通用 404（如用户不存在）                      |
| `40401` | 404  | 商品不存在或已下架     | 详情访问 `OFF_SHELF` 商品（非卖家）           |
| `40402` | 404  | 订单不存在             | 订单 id 无效                                  |
| `40901` | 409  | 用户名或邮箱已存在     | 注册唯一键冲突                                |
| `40902` | 409  | 库存不足               | 下单预扣库存失败 / 商品下架或已删除           |
| `40903` | 409  | 订单状态不允许该操作   | 非法状态流转（如 `PAID → CANCELED`）          |
| `40904` | 409  | 购物车为空             | 空购物车结算                                  |
| `50000` | 500  | 服务器内部错误         | 未捕获异常                                    |

> 预留未用：`40300`（通用无权限）、`40900`（通用冲突）在 `CLAUDE.md` 中定义，当前代码未抛出。
> 测试接口 `GET /panic` 会返回 `40000`（仅用于验证异常处理链路，非业务错误码）。

---

## 7. 关键业务规则

### 7.1 库存模型（相对旧稿有变更）

| 动作   | 库存 | 销量 | 说明                                             |
| ------ | ---- | ---- | ------------------------------------------------ |
| 下单   | **预扣**（`stock -= 数量`，条件更新防超卖） | — | 下单即占库存                                     |
| 支付   | —    | **加**（`sales += 数量`） | 只确认成交、累计销量，不再扣库存                 |
| 取消   | **回补**（`stock += 数量`） | — | 仅 `PENDING_PAYMENT` 可取消，回补下单预扣的库存   |

> 注意：这与旧稿「下单不扣库存、支付扣库存」的决策（D5）**相反**，当前实现为「下单预扣、取消回补」。

### 7.2 支付超时自动取消（本地消息表 Outbox + MQ）

- 待支付订单支付超时时长为 **10 分钟**；`OrderVO`/`OrderDetailVO` 的 `payDeadline = createdAt + 10min`。
- **下单事务内原子写消息**：`createOrders` 里随订单一起写一条 `order_timeout_outbox`（本地消息表，`deliver_at = payDeadline`），保证「订单已建」与「超时取消消息待投递」原子一致（Transactional Outbox），不再有「下单成功但消息丢失」的窗口。
- **投递（生产者侧不丢）**：`OrderTimeoutMessageRelay` 每 **5 秒**扫描**已到期**（`deliver_at <= now`）的 outbox 记录，投递到 RabbitMQ 队列，收到 broker 确认（`CompletableFuture<Boolean>` = publisher confirm）后置 `SENT`；确认失败/异常保留 `PENDING` 并累加重试次数，下轮重试——消息最终必达。
- **消费（幂等 + 手动确认）**：`OrderTimeoutConsumer` 收到消息后调用幂等的 `cancelTimeoutOrder`（复用 `WHERE status=PENDING_PAYMENT` 状态机抢占），成功 `ACCEPT`；瞬时故障有限重试（指数退避），重试耗尽 `REJECT` 由队列的 `x-dead-letter-exchange` 路由到死信队列（`order.timeout.dlq`）。
- **延迟怎么实现**：Spring Boot 4.2 的 AMQP 客户端是 `spring-amqp-client`（Qpid Proton / AMQP 1.0），**不再提供** DLX+TTL「延迟队列」能力，因此「10 分钟延迟」由 outbox 的 `deliver_at` 字段 + relay 的「到期才投递」门控实现，MQ 只负责可靠异步投递与重试；等价效果、且不依赖 broker 延迟特性。
- **依赖**：需 RabbitMQ 4.x（原生 AMQP 1.0），队列拓扑见 `rabbitmq/definitions.json`（由 `docker-compose up` 首次启动导入）。

> 与旧「30 秒轮询扫描 `PENDING_PAYMENT` 订单」方案相比：轮询是「拉模型」，延迟最多晚 30 秒、数据量大后变慢、多实例重复扫描；Outbox + MQ 是「推模型」，延迟精确到 relay 周期（5 秒）且天然可扩展、可重试、可死信兜底。

### 7.3 订单状态机

```
PENDING_PAYMENT ──pay──▶ PAID ──ship──▶ SHIPPED ──confirm──▶ COMPLETED
       │
       ├──cancel──▶ CANCELED
       └──超时自动──▶ CANCELED（回补库存）
```

状态流转由 `pay / ship / confirm / cancel` 四个动作接口承载；非法流转返回 `40903`。
并发安全的流转使用条件更新（`WHERE status = 前置状态`），防止重复扣库存/加销量/回补。

### 7.4 商品读缓存（Cache-Aside）

- `GET /products` 与 `GET /products/{id}` 走 Redis 读缓存（列表 key `product:list:*`，详情 key `product:detail:{id}`）。
- 所有写 `products` 的接口（发布/编辑/上下架/下单扣库存/支付加销量/取消回补）后**失效缓存**。
- 缓存读写/删除均 **fail-safe**：失败仅记日志、静默降级，绝不抛出异常或回滚核心业务事务。

### 7.5 快照解耦

`order_items` 冗余 `title/artist/price/subtotal`，订单详情只读快照，不随商品后续编辑/改价/下架而变化。

---

## 8. 与旧版 prompt.md 的主要差异

| 项                     | 旧稿（prompt.md）                | 当前实现                                                                 |
| ---------------------- | -------------------------------- | ------------------------------------------------------------------------ |
| Base URL               | `/api/v1`                        | 根路径 `/`（`/api/v1` 前缀未落地）                                        |
| 响应包装               | `ApiResponse<T>`                 | `Response<T>`（字段 `code` / `data` / `message`）                         |
| 会话有效期             | 30 分钟                          | 7 天滑动过期（每次请求刷新）                                              |
| 购物车接口             | 4 个（GET/POST/PUT/DELETE）      | 未实现（`cart_items` 仅被下单内部读取）                                   |
| 库存模型               | 下单不扣、支付扣、取消不补       | **下单预扣、支付只加销量、取消回补**，并新增 10 分钟超时自动取消           |
| 注册                   | nickname 可选、注册即自动登录    | nickname 必填、注册不自动登录                                            |
| `PUT /users/me` 返回   | `UserVO`                         | `SelfVO`（含 email）                                                      |
| 订单 VO                | 无 `payDeadline`                 | `OrderVO`/`OrderDetailVO` 新增 `payDeadline`（下单 + 10min）              |
| 时间字段               | ISO 8601 字符串（LocalDateTime） | `java.util.Date` 默认序列化为毫秒时间戳                                   |
| 订单日志               | 触发器写 `order_log`             | 表与 Mapper 已建，但当前 SQL 无触发器、服务层未写入（审计暂未接线）        |
| 自然语言搜索           | 无（旧稿未设计）                 | 新增 `POST /products/search`（Spring AI + DeepSeek，LLM 解析自然语言为筛选条件） |

---

## 9. 快速开始（供参考）

1. 初始化数据库：建库 `music_shop`，执行 `src/main/resources/create_table.sql`（含 `DROP TABLE IF EXISTS`，可重复执行）。
2. 启动 RabbitMQ 4.x（订单超时消息用，AMQP 1.0）：`docker compose up -d`（首次启动自动导入 `rabbitmq/definitions.json` 声明队列与死信拓扑）。
3. 按需修改 `src/main/resources/application.yaml` 中的 MySQL / Redis / AMQP 连接信息（默认 `root/123456`、`localhost:6379`、`localhost:5672`）。
4. 启动 `MusicShopBackendApplication`（默认端口 8080，已启用 `@EnableScheduling` 定时任务）。
5. 健康检查：`GET /health` 返回 `{ "code": 0, "message": "ok", "data": null }`。
