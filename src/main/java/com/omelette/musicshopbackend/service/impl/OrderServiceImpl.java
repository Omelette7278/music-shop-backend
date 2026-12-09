package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.domain.Order;
import com.omelette.musicshopbackend.domain.OrderItem;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.mapper.OrderMapper;
import com.omelette.musicshopbackend.service.*;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.vo.OrderCreateResultVO;
import com.omelette.musicshopbackend.vo.OrderDetailVO;
import com.omelette.musicshopbackend.vo.OrderItemVO;
import com.omelette.musicshopbackend.vo.OrderVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 针对表【orders(订单主表)】的数据库操作Service实现，承载订单全流程业务逻辑。
 *
 * <p>下单（拆单、预扣库存）、支付（累计销量）、取消（回补库存）涉及多表写入，
 * 使用 {@link Transactional} 保证原子性；归属校验（买家/卖家）在 Service 层完成，
 * 失败抛出对应业务码（CLAUDE.md §5.3）。
 */
@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order>
    implements OrderService {

    /** 参数错误业务码（40001 -> HTTP 400） */
    private static final int CODE_BAD_REQUEST = 40001;

    /** 无权操作该订单业务码（40302 -> HTTP 403） */
    private static final int CODE_FORBIDDEN = 40302;

    /** 订单不存在业务码（40402 -> HTTP 404） */
    private static final int CODE_ORDER_NOT_FOUND = 40402;

    /** 库存不足业务码（40902 -> HTTP 409） */
    private static final int CODE_STOCK_NOT_ENOUGH = 40902;

    /** 订单状态不允许该操作业务码（40903 -> HTTP 409） */
    private static final int CODE_STATUS_CONFLICT = 40903;

    /** 购物车为空业务码（40904 -> HTTP 409） */
    private static final int CODE_CART_EMPTY = 40904;

    /** 服务器内部错误业务码（50000 -> HTTP 500），订单号重试耗尽时返回 */
    private static final int CODE_INTERNAL_ERROR = 50000;

    /** 订单状态：待支付 */
    private static final String STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";

    /** 订单状态：已支付 */
    private static final String STATUS_PAID = "PAID";

    /** 订单状态：已发货 */
    private static final String STATUS_SHIPPED = "SHIPPED";

    /** 订单状态：已完成 */
    private static final String STATUS_COMPLETED = "COMPLETED";

    /** 订单状态：已取消 */
    private static final String STATUS_CANCELED = "CANCELED";

    /** 订单状态合法取值，与 orders 表 CHECK 约束一致 */
    private static final Set<String> VALID_STATUSES = Set.of(
            STATUS_PENDING_PAYMENT, STATUS_PAID, STATUS_SHIPPED, STATUS_COMPLETED, STATUS_CANCELED);

    /** 待支付订单支付超时时长（分钟），超过该时长未支付将自动取消并回补库存 */
    private static final long PAYMENT_TIMEOUT_MINUTES = 10;

    /** 待支付订单支付超时时长（毫秒），用于计算支付截止时间与扫描超时订单 */
    private static final long PAYMENT_TIMEOUT_MILLIS = PAYMENT_TIMEOUT_MINUTES * 60_000L;

    /** 商品状态：在售（下单扣库存条件之一） */
    private static final String PRODUCT_STATUS_ON_SALE = "ON_SALE";

    /** 订单角色：买家（我买到的） */
    private static final String ROLE_BUYER = "buyer";

    /** 订单角色：卖家（我卖出的） */
    private static final String ROLE_SELLER = "seller";

    /** 操作者：买家（支付/确认收货/取消等由买家发起的状态流转） */
    private static final String OPERATOR_BUYER = "buyer";

    /** 操作者：卖家（发货由卖家发起） */
    private static final String OPERATOR_SELLER = "seller";

    /** 操作者：系统（支付超时自动取消等由系统发起） */
    private static final String OPERATOR_SYSTEM = "system";

    /** 收货地址最大长度，与 orders 表 address 列定义一致 */
    private static final int ADDRESS_MAX_LENGTH = 255;

    /** 每页条数上限，与分页约定 CLAUDE.md §1.3 保持一致 */
    private static final int MAX_PAGE_SIZE = 24;

    /** 订单号随机后缀字符集（大写字母 + 数字） */
    private static final String ORDER_NO_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** 订单号随机后缀长度 */
    private static final int ORDER_NO_SUFFIX_LENGTH = 6;

    /** 订单号唯一索引冲突时重新生成并重试的最大次数 */
    private static final int ORDER_NO_MAX_RETRIES = 5;

    /** 订单号时间前缀格式（yyyyMMddHHmmss），如 "20261116130000" */
    private static final DateTimeFormatter ORDER_NO_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 订单明细业务服务 */
    @Autowired
    private OrderItemService orderItemService;

    /** 购物车业务服务 */
    @Autowired
    private CartItemService cartItemService;

    /** 商品业务服务（库存校验/扣减、快照来源） */
    @Autowired
    private ProductService productService;

    /** 用户业务服务（订单详情聚合买卖家） */
    @Autowired
    private UserService userService;

    /** 商品读缓存服务（扣库存/加销量/回补库存后失效缓存） */
    @Autowired
    private ProductCacheService productCacheService;

    /** 订单超时取消本地消息表（Outbox）：下单事务内原子记录待投递消息，由 relay 投递到 MQ 延迟队列 */
    @Autowired
    private OrderTimeoutOutboxService orderTimeoutOutboxService;

    /**
     * 结算下单：读取当前用户购物车，按卖家拆单生成订单，成功后清空对应购物车条目。
     *
     * <p>业务规则：
     * <ul>
     *     <li>按 {@code seller_id} 分组，每个卖家生成一张 {@code orders}；</li>
     *     <li>同一卖家多条明细聚合为 {@code order_items}，商品信息做快照；</li>
     *     <li>初始状态 {@code PENDING_PAYMENT}，下单即预扣库存（条件更新防并发超卖）；</li>
     *     <li>任一明细库存不足或商品已下架返回 {@code 40902}，整体回滚不创建订单。</li>
     * </ul>
     *
     * @param userId  当前登录用户（买家）ID
     * @param address 收货地址（原始字符串）
     * @return 生成的订单列表与数量
     */
    @Transactional
    @Override
    public OrderCreateResultVO createOrders(BigInteger userId, String address) {
        // 收货地址必填，去除首尾空白后校验长度
        String addr = StringUtils.trimToNull(address);
        if (addr == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "收货地址不能为空");
        }
        if (addr.length() > ADDRESS_MAX_LENGTH) {
            throw new BusinessException(CODE_BAD_REQUEST,
                    "收货地址长度不能超过 " + ADDRESS_MAX_LENGTH + " 个字符");
        }

        // 读取当前用户购物车（is_deleted 已由 @TableLogic 自动过滤）
        List<CartItem> cartItems = cartItemService.list(
                new LambdaQueryWrapper<CartItem>().eq(CartItem::getUserId, userId));
        if (cartItems.isEmpty()) {
            throw new BusinessException(CODE_CART_EMPTY, "购物车为空");
        }

        // 批量查询购物车关联商品，用于取卖家/价格/库存等快照信息
        Set<BigInteger> productIds = cartItems.stream()
                .map(CartItem::getProductId)
                .collect(Collectors.toSet());
        Map<BigInteger, Product> productMap = productService.listByIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        // 校验商品存在性：listByIds 会过滤已逻辑删除的商品，若购物车引用了已删除商品，
        // 后续按卖家分组与扣库存都会失败，这里先拦截（返回无法下单的库存不足）。
        for (CartItem item : cartItems) {
            if (!productMap.containsKey(item.getProductId())) {
                throw new BusinessException(CODE_STOCK_NOT_ENOUGH, "库存不足");
            }
            // TODO: 检查这段逻辑是否合理, 可去
            else {
                Product p = productMap.get(item.getProductId());
                if (!p.getStatus().equals("ON_SALE")) {
                    throw new BusinessException(CODE_STOCK_NOT_ENOUGH, "库存不足");
                }
            }
        }

        // 按卖家分组：每个卖家生成一张订单
        Map<BigInteger, List<CartItem>> groupedBySeller = cartItems.stream()
                .collect(Collectors.groupingBy(
                        item -> productMap.get(item.getProductId()).getSellerId()));

        List<Order> createdOrders = new ArrayList<>();
        List<BigInteger> cartItemIdsToRemove = new ArrayList<>();
        // 记录本次下单预扣库存的商品，用于下单成功后失效对应商品缓存
        Set<BigInteger> affectedProductIds = new HashSet<>();

        for (Map.Entry<BigInteger, List<CartItem>> entry : groupedBySeller.entrySet()) {
            BigInteger sellerId = entry.getKey();
            List<CartItem> sellerItems = entry.getValue();

            // 组装订单主表
            Order order = new Order();
            order.setOrderNo(generateOrderNo());
            order.setBuyerId(userId);
            order.setSellerId(sellerId);
            order.setStatus(STATUS_PENDING_PAYMENT);
            order.setAddress(addr);

            // 组装订单明细，商品信息做快照，小计 = 单价 × 数量
            BigDecimal totalAmount = BigDecimal.ZERO;
            List<OrderItem> orderItems = new ArrayList<>();
            for (CartItem item : sellerItems) {
                Product product = productMap.get(item.getProductId());

                // 下单即预扣库存：条件更新 stock >= 数量 且仍在售，防止并发超卖；
                // 任一明细扣减失败抛 40902，整个下单事务回滚（含本单已扣减的库存）。
                if (!deductStock(product.getId(), item.getQuantity())) {
                    throw new BusinessException(CODE_STOCK_NOT_ENOUGH, "库存不足");
                }
                affectedProductIds.add(product.getId());

                BigDecimal price = product.getPrice();
                BigDecimal subtotal = price.multiply(BigDecimal.valueOf(item.getQuantity()));

                OrderItem orderItem = new OrderItem();
                orderItem.setProductId(item.getProductId());
                orderItem.setTitle(product.getTitle());
                orderItem.setArtist(product.getArtist());
                orderItem.setPrice(price);
                orderItem.setQuantity(item.getQuantity());
                orderItem.setSubtotal(subtotal);
                orderItems.add(orderItem);

                totalAmount = totalAmount.add(subtotal);
            }
            order.setTotalAmount(totalAmount);

            // 先插入订单取得自增 ID，再回填明细的 order_id
            saveOrderWithUniqueOrderNo(order);
            for (OrderItem orderItem : orderItems) {
                orderItem.setOrderId(order.getId());
            }
            orderItemService.saveBatch(orderItems);

            // 重新查询，取回数据库默认填充的 created_at 等字段
            Order savedOrder = getById(order.getId());
            createdOrders.add(savedOrder);

            // 写入本地消息表（Outbox）：与订单创建处于同一事务，保证「订单已创建」与
            // 「超时取消消息待投递」原子一致；后续由 OrderTimeoutMessageRelay 投递延迟消息。
            // 一旦事务提交失败，outbox 记录随订单一起回滚，不会出现「有订单无消息」或反之。
            orderTimeoutOutboxService.savePending(
                    savedOrder.getId(), computePayDeadline(savedOrder.getCreatedAt()));

            // 记录待清空的购物车条目 ID
            for (CartItem item : sellerItems) {
                cartItemIdsToRemove.add(item.getId());
            }
        }

        // 成功创建后清空对应购物车条目（@TableLogic 逻辑删除）
        cartItemService.removeByIds(cartItemIdsToRemove);

        // 下单已预扣库存，失效对应商品缓存（推迟到事务提交后，fail-safe，失败不影响核心事务）
        evictProductCacheAfterCommit(affectedProductIds);

        // 附带支付截止时间，供前端展示「请尽快支付」倒计时提醒（超时未支付将自动取消并回补库存）
        List<OrderVO> orderVOs = createdOrders.stream().map(this::toOrderVO).collect(Collectors.toList());
        OrderCreateResultVO result = new OrderCreateResultVO();
        result.setOrders(orderVOs);
        result.setCount(orderVOs.size());
        return result;
    }

    /**
     * 订单列表（分页 + 角色/状态过滤）。
     *
     * @param userId   当前登录用户ID
     * @param role     角色：buyer(默认) / seller
     * @param status   订单状态过滤，可为空
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页后的订单列表
     */
    @Override
    public PageResult<OrderVO> listOrders(BigInteger userId, String role, String status, int page, int pageSize) {
        // 角色归一化：默认买家视角
        String r = (role == null || role.isBlank()) ? ROLE_BUYER : role.trim();
        if (!ROLE_BUYER.equals(r) && !ROLE_SELLER.equals(r)) {
            throw new BusinessException(CODE_BAD_REQUEST, "角色取值非法");
        }

        // 状态过滤（可选），需为合法状态码
        String st = StringUtils.trimToNull(status);
        if (st != null && !VALID_STATUSES.contains(st)) {
            throw new BusinessException(CODE_BAD_REQUEST, "订单状态取值非法");
        }

        // 分页参数归一化：page 最小为 1，pageSize 限制在 [1, 24]
        int currentPage = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);

        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<>();
        // 按角色过滤：买家视角查 buyer_id，卖家视角查 seller_id（走对应索引）
        if (ROLE_BUYER.equals(r)) {
            wrapper.eq(Order::getBuyerId, userId);
        } else {
            wrapper.eq(Order::getSellerId, userId);
        }
        if (st != null) {
            wrapper.eq(Order::getStatus, st);
        }
        // 按下单时间倒序，id 倒序作为稳定次级排序，保证分页结果确定
        wrapper.orderByDesc(Order::getCreatedAt).orderByDesc(Order::getId);

        Page<Order> pageParam = new Page<>(currentPage, size);
        IPage<Order> result = page(pageParam, wrapper);

        List<OrderVO> list = result.getRecords().stream()
                .map(this::toOrderVO)
                .collect(Collectors.toList());
        return PageResult.of(list, result.getTotal(), currentPage, size);
    }

    /**
     * 订单详情：仅买家或卖家可见，否则 40302。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 订单详情
     */
    @Override
    public OrderDetailVO getOrderDetail(BigInteger userId, BigInteger orderId) {
        Order order = requireOrder(orderId);
        // 归属校验：仅订单买家或卖家可查看详情
        if (!userId.equals(order.getBuyerId()) && !userId.equals(order.getSellerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该订单");
        }
        return buildOrderDetail(order);
    }

    /**
     * 模拟支付：校验待支付状态后累计销量，状态置 PAID（仅买家）。
     *
     * <p>库存已在下单时预扣，支付阶段仅累计销量（成交确认），不再扣减库存。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    @Transactional
    @Override
    public OrderDetailVO payOrder(BigInteger userId, BigInteger orderId) {
        Order order = requireOrder(orderId);
        // 归属校验：仅买家可支付
        if (!userId.equals(order.getBuyerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该订单");
        }
        // 状态校验：仅待支付订单可支付
        if (!STATUS_PENDING_PAYMENT.equals(order.getStatus())) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }

        List<OrderItem> items = orderItemService.list(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));

        // 原子流转状态（PENDING_PAYMENT -> PAID），防止并发重复支付导致销量重复累计
        if (!updateStatusIf(orderId, STATUS_PENDING_PAYMENT, STATUS_PAID, OPERATOR_BUYER)) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }

        // 库存已在下单时预扣，支付仅累计销量（成交确认）
        Set<BigInteger> affectedProductIds = items.stream()
                .map(OrderItem::getProductId)
                .collect(Collectors.toSet());
        for (OrderItem item : items) {
            increaseSales(item.getProductId(), item.getQuantity());
        }

        // 销量变化影响商品列表/详情，失效对应商品缓存（推迟到事务提交后，fail-safe）
        evictProductCacheAfterCommit(affectedProductIds);

        return buildOrderDetail(getById(orderId));
    }

    /**
     * 卖家发货：状态 PAID -> SHIPPED（仅卖家）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    @Transactional
    @Override
    public OrderDetailVO shipOrder(BigInteger userId, BigInteger orderId) {
        Order order = requireOrder(orderId);
        // 归属校验：仅卖家可发货
        if (!userId.equals(order.getSellerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该订单");
        }
        // 状态校验：仅已支付订单可发货
        if (!STATUS_PAID.equals(order.getStatus())) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }
        // 原子流转状态（PAID -> SHIPPED），防止并发重复发货
        if (!updateStatusIf(orderId, STATUS_PAID, STATUS_SHIPPED, OPERATOR_SELLER)) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }
        return buildOrderDetail(getById(orderId));
    }

    /**
     * 买家确认收货：状态 SHIPPED -> COMPLETED（仅买家）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    @Transactional
    @Override
    public OrderDetailVO confirmOrder(BigInteger userId, BigInteger orderId) {
        Order order = requireOrder(orderId);
        // 归属校验：仅买家可确认收货
        if (!userId.equals(order.getBuyerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该订单");
        }
        // 状态校验：仅已发货订单可确认收货
        if (!STATUS_SHIPPED.equals(order.getStatus())) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }
        // 原子流转状态（SHIPPED -> COMPLETED），防止并发重复确认
        if (!updateStatusIf(orderId, STATUS_SHIPPED, STATUS_COMPLETED, OPERATOR_BUYER)) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }
        return buildOrderDetail(getById(orderId));
    }

    /**
     * 取消订单：状态 PENDING_PAYMENT -> CANCELED（仅买家）。
     *
     * <p>仅待支付订单可取消；下单时已预扣库存，取消需回补库存，否则 {@code 40903}。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    @Transactional
    @Override
    public OrderDetailVO cancelOrder(BigInteger userId, BigInteger orderId) {
        Order order = requireOrder(orderId);
        // 归属校验：仅买家可取消
        if (!userId.equals(order.getBuyerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该订单");
        }
        // 状态校验：仅待支付订单可取消
        if (!STATUS_PENDING_PAYMENT.equals(order.getStatus())) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }

        // 原子流转状态并回补库存；并发下若订单已被支付/取消则返回 false，避免库存重复回补
        if (!cancelAndRestock(orderId, OPERATOR_BUYER)) {
            throw new BusinessException(CODE_STATUS_CONFLICT, "订单状态不允许该操作");
        }

        return buildOrderDetail(getById(orderId));
    }

    /**
     * 幂等地取消超时未支付订单并回补库存（供 MQ 延迟消息消费者调用）。
     *
     * <p>复用在 DB 层的状态机抢占 {@link #cancelAndRestock}（{@code WHERE status=PENDING_PAYMENT}
     * 原子流转），只有抢占成功的一方回补库存。因此消息重复投递、消费者重试、以及与买家
     * 手动取消并发，都不会重复回补库存；消息到达时订单已支付/已取消则返回 false，消费者直接
     * 视为「处理完成」ack 跳过。
     *
     * @param orderId 订单ID
     * @return 状态流转成功（并回补库存）返回 true；订单已非待支付（已支付/已取消/不存在）返回 false
     */
    @Transactional
    @Override
    public boolean cancelTimeoutOrder(BigInteger orderId) {
        return cancelAndRestock(orderId, OPERATOR_SYSTEM);
    }

    /**
     * 查询订单，不存在返回 {@code 40402}。
     *
     * @param orderId 订单ID
     * @return 订单实体
     */
    private Order requireOrder(BigInteger orderId) {
        Order order = getById(orderId);
        if (order == null) {
            throw new BusinessException(CODE_ORDER_NOT_FOUND, "订单不存在");
        }
        return order;
    }

    /**
     * 原子地按前置状态流转订单状态，返回是否更新成功（0 行表示前置状态不满足）。
     *
     * <p>用于支付/取消等会连带改动商品库存/销量的动作，通过条件更新防止并发重复执行
     * （例如并发两次支付只能成功一次，避免销量重复累计或库存重复回补）。
     *
     * @param orderId    订单ID
     * @param fromStatus 前置状态
     * @param toStatus   目标状态
     * @return 更新成功返回 true；前置状态不满足返回 false
     */
    private boolean updateStatusIf(BigInteger orderId, String fromStatus, String toStatus, String operator) {
        // 设置操作者会话变量，供 order_log 触发器读取；需与下方 UPDATE 处于同一事务/连接
        baseMapper.setOrderOperator(operator);
        try {
            LambdaUpdateWrapper<Order> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(Order::getId, orderId)
                    .eq(Order::getStatus, fromStatus)
                    .set(Order::getStatus, toStatus);
            return update(wrapper);
        } finally {
            baseMapper.clearOrderOperator();
        }
    }

    /**
     * 下单预扣库存：条件更新 {@code stock >= 数量 且 status = ON_SALE}，防止并发超卖。
     *
     * @param productId 商品ID
     * @param quantity  扣减数量
     * @return 扣减成功返回 true；库存不足或商品已下架返回 false
     */
    private boolean deductStock(BigInteger productId, int quantity) {
        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, productId)
                .ge(Product::getStock, quantity)
                .eq(Product::getStatus, PRODUCT_STATUS_ON_SALE)
                .setSql("stock = stock - {0}", quantity);
        return productService.update(wrapper);
    }

    /**
     * 支付累计销量（成交确认），不扣库存。
     *
     * @param productId 商品ID
     * @param quantity  成交数量
     */
    private void increaseSales(BigInteger productId, int quantity) {
        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, productId)
                .setSql("sales = sales + {0}", quantity);
        productService.update(wrapper);
    }

    /**
     * 取消订单回补库存（下单时已预扣）。
     *
     * @param productId 商品ID
     * @param quantity  回补数量
     */
    private void restock(BigInteger productId, int quantity) {
        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, productId)
                .setSql("stock = stock + {0}", quantity);
        productService.update(wrapper);
    }

    /**
     * 原子地取消待支付订单并回补库存（下单时已预扣）。
     *
     * <p>使用条件更新 {@code PENDING_PAYMENT -> CANCELED} 抢占状态流转，只有抢占成功的一方
     * 才回补库存，从而避免与并发支付/取消竞争导致库存重复回补或漏补。
     *
     * @param orderId  订单ID
     * @param operator 操作者（buyer / system），写入 order_log
     * @return 状态流转成功（并回补库存）返回 true；订单已非待支付返回 false
     */
    private boolean cancelAndRestock(BigInteger orderId, String operator) {
        List<OrderItem> items = orderItemService.list(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, orderId));

        // 原子流转状态（PENDING_PAYMENT -> CANCELED），失败说明订单已被支付/取消
        if (!updateStatusIf(orderId, STATUS_PENDING_PAYMENT, STATUS_CANCELED, operator)) {
            return false;
        }

        // 回补下单时预扣的库存
        Set<BigInteger> affectedProductIds = items.stream()
                .map(OrderItem::getProductId)
                .collect(Collectors.toSet());
        for (OrderItem item : items) {
            restock(item.getProductId(), item.getQuantity());
        }

        // 库存回补影响商品列表/详情，失效对应商品缓存（推迟到事务提交后，fail-safe）
        evictProductCacheAfterCommit(affectedProductIds);
        return true;
    }

    /**
     * 在事务提交后失效商品缓存（写 DB → 提交 → 再 evict）。
     *
     * <p>下单预扣库存 / 支付累计销量 / 取消回补库存均发生在事务内，若在提交前就失效缓存，
     * 会留下「版本已 +1、但 DB 尚未提交」的窗口：并发读可回源到未提交前的旧值并写回缓存
     * （详见 Process.md 3.1.8）。因此把失效动作推迟到事务提交之后执行；事务回滚则跳过
     * （此时缓存无需失效，仍与回滚后的 DB 一致）。
     *
     * @param productIds 受影响商品 ID 集合
     */
    private void evictProductCacheAfterCommit(Set<BigInteger> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return;
        }
        // 注册同步前先做快照，避免集合在事务提交前被外部修改
        List<BigInteger> snapshot = new ArrayList<>(productIds);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (BigInteger productId : snapshot) {
                        productCacheService.evict(productId);
                    }
                }
            });
        } else {
            // 防御性分支：无活动事务时立即失效（正常业务路径不会走到这里）
            for (BigInteger productId : snapshot) {
                productCacheService.evict(productId);
            }
        }
    }

    /**
     * 将订单实体转换为列表项视图对象，并附带支付截止时间。
     *
     * <p>支付截止时间用于前端展示「请尽快支付」倒计时提醒，超时未支付将由定时任务自动取消并回补库存。
     *
     * @param order 订单实体
     * @return 订单列表项视图对象（含支付截止时间）
     */
    private OrderVO toOrderVO(Order order) {
        OrderVO vo = OrderVO.from(order);
        vo.setPayDeadline(computePayDeadline(order.getCreatedAt()));
        return vo;
    }

    /**
     * 计算订单支付截止时间：下单时间 + 支付超时时长（10 分钟）。
     *
     * @param createdAt 下单时间
     * @return 支付截止时间；下单时间为空时返回 null
     */
    private Date computePayDeadline(Date createdAt) {
        if (createdAt == null) {
            return null;
        }
        return new Date(createdAt.getTime() + PAYMENT_TIMEOUT_MILLIS);
    }

    /**
     * 聚合订单详情：订单主表 + 明细 + 买卖家摘要。
     *
     * @param order 订单实体
     * @return 订单详情视图对象
     */
    private OrderDetailVO buildOrderDetail(Order order) {
        // 明细按 id 升序，保证展示顺序稳定
        List<OrderItem> items = orderItemService.list(
                new LambdaQueryWrapper<OrderItem>()
                        .eq(OrderItem::getOrderId, order.getId())
                        .orderByAsc(OrderItem::getId));
        List<OrderItemVO> itemVOs = items.stream().map(OrderItemVO::from).collect(Collectors.toList());

        User buyer = order.getBuyerId() == null ? null : userService.getById(order.getBuyerId());
        User seller = order.getSellerId() == null ? null : userService.getById(order.getSellerId());

        OrderDetailVO detail = OrderDetailVO.of(order, buyer, seller, itemVOs);
        // 附带支付截止时间，供前端展示「请尽快支付」倒计时提醒
        detail.setPayDeadline(computePayDeadline(order.getCreatedAt()));
        return detail;
    }

    /**
     * 生成订单号：时间前缀（yyyyMMddHHmmss）+ 6 位随机大写字母数字后缀。
     *
     * <p>如 {@code "20261116130000A1B2C3"}；随机后缀用于区分同一秒内生成的多个订单，
     * 数据库 {@code uk_order_no} 唯一索引兜底防重。
     *
     * @return 订单号字符串
     */
    private String generateOrderNo() {
        String timestamp = LocalDateTime.now().format(ORDER_NO_TIME_FORMATTER);
        StringBuilder suffix = new StringBuilder(ORDER_NO_SUFFIX_LENGTH);
        for (int i = 0; i < ORDER_NO_SUFFIX_LENGTH; i++) {
            suffix.append(ORDER_NO_CHARS.charAt(ThreadLocalRandom.current().nextInt(ORDER_NO_CHARS.length())));
        }
        return timestamp + suffix;
    }

    /**
     * 保存订单，订单号唯一索引冲突时重新生成订单号并重试。
     *
     * <p>订单号由时间戳（yyyyMMddHHmmss）+ 6 位随机大写字母数字后缀组成，同一秒高并发下
     * 存在极小概率碰撞，数据库 {@code uk_order_no} 唯一索引兜底。此处捕获
     * {@link DuplicateKeyException} 后重新生成订单号重试（MySQL 唯一键冲突仅回滚当前语句，
     * 事务仍可继续）。重试耗尽则抛出业务异常，避免向客户端暴露 500。
     *
     * @param order 待保存的订单主表实体（保存成功后其自增 ID 会被回填）
     */
    private void saveOrderWithUniqueOrderNo(Order order) {
        for (int attempt = 0; ; attempt++) {
            try {
                save(order);
                return;
            } catch (DuplicateKeyException e) {
                if (attempt + 1 >= ORDER_NO_MAX_RETRIES) {
                    throw new BusinessException(CODE_INTERNAL_ERROR, "订单创建失败，请稍后重试");
                }
                // 订单号碰撞（极小概率），重新生成后再试
                order.setOrderNo(generateOrderNo());
            }
        }
    }

}
