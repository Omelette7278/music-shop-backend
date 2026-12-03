package com.omelette.musicshopbackend.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 分页响应包装类。
 * <p>
 * 所有列表类接口统一使用该结构返回分页数据（CLAUDE.md §1.3）：
 * <ul>
 *     <li>{@code list} —— 当前页数据</li>
 *     <li>{@code total} —— 符合条件的总条数</li>
 *     <li>{@code page} —— 当前页码（从 1 开始）</li>
 *     <li>{@code pageSize} —— 每页条数</li>
 * </ul>
 *
 * @param <T> 列表元素类型
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class PageResult<T> {

    /** 当前页数据列表 */
    private List<T> list;

    /** 符合条件的总条数 */
    private long total;

    /** 当前页码（从 1 开始） */
    private int page;

    /** 每页条数 */
    private int pageSize;

    /**
     * 构造分页结果对象。
     *
     * @param list     当前页数据
     * @param total    符合条件的总条数
     * @param page     当前页码
     * @param pageSize 每页条数
     * @param <T>      列表元素类型
     * @return 分页结果对象
     */
    public static <T> PageResult<T> of(List<T> list, long total, int page, int pageSize) {
        return new PageResult<>(list, total, page, pageSize);
    }
}
