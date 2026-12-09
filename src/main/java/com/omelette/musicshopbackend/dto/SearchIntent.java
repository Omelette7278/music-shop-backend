package com.omelette.musicshopbackend.dto;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * 自然语言搜索解析出的结构化筛选条件（LLM 输出）。
 *
 * <p>字段与 {@code GET /products} 的查询参数一一对应；LLM 未提及的字段为 null，
 * 由服务层忽略。价格用 {@link BigDecimal} 接收（对 JSON 数字与字符串都兼容），
 * 序列化回客户端时展示为数字。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SearchIntent {

    /** 关键词，标题/艺术家模糊匹配 */
    private String keyword;

    /** 流派英文码：ROCK/JAZZ/CLASSICAL/POP/ELECTRONIC/FOLK */
    private String genre;

    /** 最低价格（元） */
    private BigDecimal minPrice;

    /** 最高价格（元） */
    private BigDecimal maxPrice;

    /** 最早发行年份 */
    private Integer minYear;

    /** 最晚发行年份 */
    private Integer maxYear;

    /** 排序：latest/price_asc/price_desc/sales_desc/year_desc/year_asc */
    private String sort;
}
