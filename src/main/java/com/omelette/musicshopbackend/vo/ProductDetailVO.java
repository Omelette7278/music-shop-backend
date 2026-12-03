package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 商品详情视图对象。
 *
 * <p>在 {@link ProductVO} 基础上增加 {@code description} 简介字段（CLAUDE.md §6.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ProductDetailVO extends ProductVO {

    /** 简介 */
    private String description;

    /**
     * 将商品实体与卖家转换为商品详情视图对象。
     *
     * @param product 商品实体
     * @param seller  卖家用户实体，可为 null
     * @return 商品详情视图对象
     */
    public static ProductDetailVO from(Product product, User seller) {
        ProductDetailVO vo = new ProductDetailVO();
        vo.populate(product, seller);
        vo.setDescription(product.getDescription());
        return vo;
    }
}
