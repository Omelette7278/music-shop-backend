package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.domain.Product;
import lombok.Data;

import java.math.BigInteger;

/**
 * 购物车条目视图对象。
 *
 * <p>用于购物车 {@link CartVO} 中的单条目展示，聚合商品标题/艺术家/封面/单价/当前库存等信息。
 * 金额（单价、小计）以字符串形式返回，避免前端浮点精度误差（CLAUDE.md §1.1）。
 */
@Data
public class CartItemVO {

    /** 购物车条目ID */
    private BigInteger id;

    /** 商品ID（关联，供前端跳转详情） */
    private BigInteger productId;

    /** 商品标题 */
    private String title;

    /** 艺术家/歌手 */
    private String artist;

    /** 封面图 URL */
    private String cover;

    /** 商品单价（字符串形式，如 "59.00"） */
    private String price;

    /** 购物车中的数量 */
    private Integer quantity;

    /** 商品当前库存 */
    private Integer stock;

    /** 小计 = 单价 × 数量（字符串形式，如 "118.00"） */
    private String subtotal;

    /**
     * 将购物车条目与商品聚合为视图对象。
     *
     * <p>仅填充条目基础字段与商品公开字段，小计 {@code subtotal} 由服务层按「单价 × 数量」计算后回填。
     *
     * @param item    购物车条目实体
     * @param product 商品实体，可为 null（商品已删除时）
     * @return 购物车条目视图对象
     */
    public static CartItemVO from(CartItem item, Product product) {
        CartItemVO vo = new CartItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setQuantity(item.getQuantity());
        if (product != null) {
            vo.setTitle(product.getTitle());
            vo.setArtist(product.getArtist());
            vo.setCover(product.getCover());
            // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
            vo.setPrice(product.getPrice() == null ? null : product.getPrice().toPlainString());
            vo.setStock(product.getStock());
        }
        return vo;
    }
}
