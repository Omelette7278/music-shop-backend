package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Date;

/**
 * 商品表
 * @TableName product
 */
@TableName(value ="products")
@Data
public class Product {
    /**
     * 商品ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 卖家用户ID
     */
    private BigInteger sellerId;

    /**
     * 标题
     */
    private String title;

    /**
     * 艺术家/歌手
     */
    private String artist;

    /**
     * 流派
     */
    private String genre;

    /**
     * 发行年份
     */
    private Integer releaseYear;

    /**
     * 售价
     */
    private BigDecimal price;

    /**
     * 库存数量
     */
    private Integer stock;

    /**
     * 成色
     */
    private String cond;

    /**
     * 封面图 URL
     */
    private String cover;

    /**
     * 简介
     */
    private String description;

    /**
     * 累计销量
     */
    private Integer sales;

    /**
     * 商品状态
     */
    private String status;

    /**
     * 创建时间
     */
    private Date createdAt;

    /**
     * 更新时间
     */
    private Date updatedAt;

    /**
     * 逻辑删除标记
     */
    @TableLogic
    private Integer isDeleted;
}
