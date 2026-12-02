package com.omelette.musicshopbackend;

import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.domain.Order;
import com.omelette.musicshopbackend.domain.OrderItem;
import com.omelette.musicshopbackend.domain.OrderLog;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.service.CartItemService;
import com.omelette.musicshopbackend.service.OrderItemService;
import com.omelette.musicshopbackend.service.OrderLogService;
import com.omelette.musicshopbackend.service.OrderService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.UserUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 批量插入随机测试用户。
 *
 * <p>运行前需确保本地 MySQL 已启动，且 {@code application.yaml} 中配置的数据库已存在，
 * 建表脚本会随 {@code spring.sql.init} 自动执行。
 */
@SpringBootTest
public class InsertData {

    /** 需要生成的用户数量 */
    private static final int USER_COUNT = 5000;

    /** 所有用户的统一明文密码 */
    private static final String RAW_PASSWORD = "1234567890";

    /** 分批插入的批次大小，避免单次 SQL 过大 */
    private static final int BATCH_SIZE = 1000;

    /** 随机字符串字符集：小写字母 + 数字 */
    private static final char[] CHARS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    /** 除 users 外每张表需要插入的数据量 */
    private static final int DATA_COUNT = 5000;

    /** 商品流派候选值 */
    private static final String[] GENRES = {"Rock", "Jazz", "Pop", "Classical", "Hip-Hop", "Electronic", "Folk", "Blues"};

    /** 商品成色候选值（与建表 CHECK 约束一致） */
    private static final String[] CONDS = {"NEW", "LIKE_NEW", "LIGHTLY_USED", "HEAVILY_USED"};

    /** 商品状态候选值（与建表 CHECK 约束一致） */
    private static final String[] PRODUCT_STATUSES = {"ON_SALE", "OFF_SHELF"};

    /** 订单状态候选值（与建表 CHECK 约束一致） */
    private static final String[] ORDER_STATUSES = {"PENDING_PAYMENT", "PAID", "SHIPPED", "COMPLETED", "CANCELED"};

    /** 订单日志操作者候选值 */
    private static final String[] OPERATORS = {"buyer", "seller", "system"};

    @Autowired
    private UserService userService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CartItemService cartItemService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderItemService orderItemService;

    @Autowired
    private OrderLogService orderLogService;

    @Test
    void insertUsers() {
        // 明文密码相同，只加密一次并复用密文，避免对 5000 个用户重复执行高开销的 BCrypt 运算
        String encodedPassword = UserUtils.encodePassword(RAW_PASSWORD);

        // username、email 两列均有唯一索引，用 Set 保证不重复
        Set<String> usernames = new HashSet<>();
        Set<String> emails = new HashSet<>();

        List<User> users = new ArrayList<>(USER_COUNT);
        for (int i = 1; i <= USER_COUNT; i++) {
            User user = new User();
            user.setUsername(generateUniqueUsername(usernames));
            user.setPasswordHash(encodedPassword);
            user.setNickname("用户_" + randomString(6));
            user.setEmail(generateUniqueEmail(emails));
            user.setAvatar(randomAvatar());
            user.setBio("随机测试用户，编号 " + i);
            // id / createdAt / updatedAt / isDeleted 均由数据库默认值填充，无需手动设置
            users.add(user);
        }

        userService.saveBatch(users, BATCH_SIZE);
        System.out.println("成功插入 " + USER_COUNT + " 个随机用户，明文密码均为: " + RAW_PASSWORD);
    }

    /**
     * 一次性调用所有 insertXxx() 方法，插入全部测试数据。
     *
     * <p>调用顺序遵循外键依赖：先插 users，再插 products，然后依次是
     * cart_items、orders、order_items、order_log，确保关联 ID 均有效。
     */
    @Test
    void insertData() {
        insertUsers();
        insertProducts();
        insertCartItems();
        insertOrders();
        insertOrderItems();
        insertOrderLogs();
    }

    /** 生成不重复的用户名 */
    private String generateUniqueUsername(Set<String> used) {
        String username;
        do {
            username = "user_" + randomString(8);
        } while (!used.add(username));
        return username;
    }

    /** 生成不重复的邮箱 */
    private String generateUniqueEmail(Set<String> used) {
        String email;
        do {
            email = randomString(10) + "@example.com";
        } while (!used.add(email));
        return email;
    }

    /** 随机头像占位（颜色） */
    private String randomAvatar() {
        String[] colors = {"default", "#ff5722", "#2196f3", "#4caf50", "#ff9800", "#9c27b0"};
        return colors[ThreadLocalRandom.current().nextInt(colors.length)];
    }

    /** 生成指定长度的随机字符串 */
    private String randomString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CHARS[ThreadLocalRandom.current().nextInt(CHARS.length)]);
        }
        return sb.toString();
    }

    @Test
    void insertProducts() {
        List<Product> products = new ArrayList<>(DATA_COUNT);
        for (int i = 1; i <= DATA_COUNT; i++) {
            Product product = new Product();
            // seller_id 关联 users.id，取 1..5000 之间的已存在用户
            product.setSellerId(randomId(DATA_COUNT));
            product.setTitle("专辑_" + randomString(6));
            product.setArtist("歌手_" + randomString(5));
            product.setGenre(randomPick(GENRES));
            product.setReleaseYear(ThreadLocalRandom.current().nextInt(1950, 2027));
            product.setPrice(randomPrice(1000));
            product.setStock(ThreadLocalRandom.current().nextInt(0, 1001));
            product.setCond(randomPick(CONDS));
            product.setCover("https://example.com/cover/" + randomString(8) + ".jpg");
            product.setDescription("随机测试商品，编号 " + i);
            product.setSales(ThreadLocalRandom.current().nextInt(0, 10001));
            product.setStatus(randomPick(PRODUCT_STATUSES));
            // id / created_at / updated_at / is_deleted 均由数据库默认值填充，无需手动设置
            products.add(product);
        }

        // 使用 Service 层批量插入，按 BATCH_SIZE 分批提交，避免单次 SQL 过大
        productService.saveBatch(products, BATCH_SIZE);
        System.out.println("成功插入 " + DATA_COUNT + " 个随机商品");
    }

    @Test
    void insertCartItems() {
        // (user_id, product_id) 有唯一索引，用 Set 保证不重复
        Set<String> usedPairs = new HashSet<>();
        List<CartItem> cartItems = new ArrayList<>(DATA_COUNT);
        for (int i = 1; i <= DATA_COUNT; i++) {
            int userId;
            int productId;
            do {
                userId = ThreadLocalRandom.current().nextInt(1, DATA_COUNT + 1);
                productId = ThreadLocalRandom.current().nextInt(1, DATA_COUNT + 1);
            } while (!usedPairs.add(userId + "_" + productId));

            CartItem cartItem = new CartItem();
            cartItem.setUserId(BigInteger.valueOf(userId));
            cartItem.setProductId(BigInteger.valueOf(productId));
            cartItem.setQuantity(ThreadLocalRandom.current().nextInt(1, 11));
            cartItems.add(cartItem);
        }

        cartItemService.saveBatch(cartItems, BATCH_SIZE);
        System.out.println("成功插入 " + DATA_COUNT + " 条随机购物车条目");
    }

    @Test
    void insertOrders() {
        // order_no 有唯一索引，用 Set 保证不重复
        Set<String> orderNos = new HashSet<>();
        List<Order> orders = new ArrayList<>(DATA_COUNT);
        for (int i = 1; i <= DATA_COUNT; i++) {
            Order order = new Order();
            order.setOrderNo(generateUniqueOrderNo(orderNos));
            order.setBuyerId(randomId(DATA_COUNT));
            order.setSellerId(randomId(DATA_COUNT));
            order.setTotalAmount(randomPrice(5000));
            order.setStatus(randomPick(ORDER_STATUSES));
            order.setAddress("收货地址_" + randomString(12));
            orders.add(order);
        }

        orderService.saveBatch(orders, BATCH_SIZE);
        System.out.println("成功插入 " + DATA_COUNT + " 个随机订单");
    }

    @Test
    void insertOrderItems() {
        List<OrderItem> orderItems = new ArrayList<>(DATA_COUNT);
        for (int i = 1; i <= DATA_COUNT; i++) {
            BigDecimal price = randomPrice(1000);
            int quantity = ThreadLocalRandom.current().nextInt(1, 11);

            OrderItem orderItem = new OrderItem();
            // order_id 关联 orders.id、product_id 关联 products.id，取 1..5000 之间的已存在记录
            orderItem.setOrderId(randomId(DATA_COUNT));
            orderItem.setProductId(randomId(DATA_COUNT));
            orderItem.setTitle("商品快照_" + randomString(6));
            orderItem.setArtist("艺术家_" + randomString(5));
            orderItem.setPrice(price);
            orderItem.setQuantity(quantity);
            // 小计 = 单价 * 数量
            orderItem.setSubtotal(price.multiply(BigDecimal.valueOf(quantity)));
            orderItems.add(orderItem);
        }

        orderItemService.saveBatch(orderItems, BATCH_SIZE);
        System.out.println("成功插入 " + DATA_COUNT + " 条随机订单明细");
    }

    @Test
    void insertOrderLogs() {
        List<OrderLog> orderLogs = new ArrayList<>(DATA_COUNT);
        for (int i = 1; i <= DATA_COUNT; i++) {
            OrderLog orderLog = new OrderLog();
            // order_id 关联 orders.id，取 1..5000 之间的已存在记录
            orderLog.setOrderId(randomId(DATA_COUNT));
            orderLog.setFromStatus(randomPick(ORDER_STATUSES));
            orderLog.setToStatus(randomPick(ORDER_STATUSES));
            orderLog.setOperator(randomPick(OPERATORS));
            orderLogs.add(orderLog);
        }

        orderLogService.saveBatch(orderLogs, BATCH_SIZE);
        System.out.println("成功插入 " + DATA_COUNT + " 条随机订单日志");
    }

    /** 随机选取数组中的一个元素 */
    private String randomPick(String[] array) {
        return array[ThreadLocalRandom.current().nextInt(array.length)];
    }

    /** 生成 1..bound 之间的随机 ID（对应已存在记录的 id） */
    private BigInteger randomId(int bound) {
        return BigInteger.valueOf(ThreadLocalRandom.current().nextLong(1, bound + 1L));
    }

    /** 生成 0.01..maxYuan 之间的随机金额（保留两位小数） */
    private BigDecimal randomPrice(int maxYuan) {
        long cents = ThreadLocalRandom.current().nextLong(1, maxYuan * 100L + 1);
        return BigDecimal.valueOf(cents, 2);
    }

    /** 生成不重复的订单号 */
    private String generateUniqueOrderNo(Set<String> used) {
        String orderNo;
        do {
            orderNo = "NO" + System.currentTimeMillis() + randomString(4);
        } while (!used.add(orderNo));
        return orderNo;
    }
}
