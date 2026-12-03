package com.omelette.musicshopbackend.utils;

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
}
