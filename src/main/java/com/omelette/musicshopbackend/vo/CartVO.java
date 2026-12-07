package com.omelette.musicshopbackend.vo;

import lombok.Data;

import java.util.List;

/**
 * 购物车视图对象。
 *
 * <p>对应 {@code GET /cart} 及加购/改数量接口的响应数据，聚合购物车条目列表、总数量与总金额。
 * 总金额以字符串形式返回，避免前端浮点精度误差（CLAUDE.md §1.1）。
 */
@Data
public class CartVO {

    /** 购物车条目列表 */
    private List<CartItemVO> items;

    /** 总数量（各条目数量之和） */
    private Integer totalQuantity;

    /** 总金额（各条目小计之和，字符串形式，如 "118.00"） */
    private String totalAmount;
}
