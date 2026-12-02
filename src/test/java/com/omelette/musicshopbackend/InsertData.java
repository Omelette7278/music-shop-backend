package com.omelette.musicshopbackend;

import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.UserUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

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

    @Autowired
    private UserService userService;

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
}
