package com.omelette.musicshopbackend.service;

import com.omelette.musicshopbackend.vo.NaturalSearchResult;

/**
 * 自然语言搜索服务：把用户的一句话需求解析成结构化筛选条件并检索商品。
 */
public interface NaturalSearchService {

    /**
     * 自然语言搜索。
     *
     * @param query    自然语言搜索词（必填，非空）
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 解析出的筛选条件 + 分页搜索结果
     */
    NaturalSearchResult search(String query, int page, int pageSize);
}
