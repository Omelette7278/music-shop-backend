package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.dto.SearchIntent;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 自然语言搜索响应：返回 LLM 理解出的筛选条件 + 搜索结果。
 *
 * <p>携带 {@link SearchIntent} 便于前端展示「我理解你想找什么」，也方便联调排查。
 */
@Data
@AllArgsConstructor
public class NaturalSearchResult {

    /** LLM 解析出的结构化筛选条件 */
    private SearchIntent intent;

    /** 搜索结果（复用 {@code GET /products} 的分页结构） */
    private PageResult<ProductVO> page;
}
