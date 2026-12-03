package com.omelette.musicshopbackend.utils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 通用字符串工具类。
 *
 * <p>提供与业务无关的通用字符串静态方法，供各控制器、服务复用。
 */
public class StringUtils {

    /** 私有构造方法，禁止实例化。 */
    private StringUtils() {}

    /**
     * 去除字符串首尾空白，空白字符串返回 null。
     *
     * <p>用于将「未填写」与「只填了空白」统一归一化为 {@code null}，
     * 便于后续做「是否提供该字段」的判断。
     *
     * @param value 待处理字符串
     * @return 去除空白后的字符串；value 为 null 或去除空白后为空串时返回 null
     */
    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 构造列表缓存 key 后缀：对归一化后的查询参数做 MD5（UUID v3 基于 MD5），
     * 使用不可见分隔符避免参数内容之间的歧义碰撞。
     */
    public static String buildListCacheKey(Object... objs) {
        List<String> objString = new ArrayList<>();
        for (Object o : objs) {
            objString.add(nvl(o));
        }
        String canonical = String.join("\u001F", objString.toArray(new String[0]));
        return UUID.nameUUIDFromBytes(canonical.getBytes(StandardCharsets.UTF_8)).toString();
    }

    /**
     * null 转空字符串，用于缓存 key 拼接。
     */
    public static String nvl(Object obj) {
        return (obj == null) ? "" : String.valueOf(obj);
    }
}
