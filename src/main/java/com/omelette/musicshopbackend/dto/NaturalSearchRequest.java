package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 自然语言搜索请求体，对应 {@code POST /products/search}。
 */
@Data
public class NaturalSearchRequest {

    /** 自然语言搜索词，如「找一张 90 年代古典乐 CD，100 元以内」 */
    private String query;

    /** 页码（可选，缺省 1） */
    private Integer page;

    /** 每页条数（可选，缺省 12） */
    private Integer pageSize;
}
