package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 购物车条目表
 * @TableName cartItem
 */
@TableName(value ="cart_items")
@Data
public class CartItem {
    /**
     * 条目ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 买家用户ID
     */
    private BigInteger userId;

    /**
     * 商品ID
     */
    private BigInteger productId;

    /**
     * 数量
     */
    private Integer quantity;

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
