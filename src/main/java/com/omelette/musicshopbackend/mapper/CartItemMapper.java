package com.omelette.musicshopbackend.mapper;

import com.omelette.musicshopbackend.domain.CartItem;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.math.BigInteger;

/**
* @author 20532
* @description 针对表【cartItem(购物车条目表)】的数据库操作Mapper
* @createDate 2026-12-02 20:30:00
* @Entity com.omelette.musicshopbackend.domain.CartItem
*/
public interface CartItemMapper extends BaseMapper<CartItem> {

    /**
     * 加入购物车（原子 upsert）：同一用户对同一商品仅保留一条记录。
     *
     * <p>依赖唯一索引 {@code uk_user_product(user_id, product_id)}，在一条 SQL 内处理三种情形：
     * <ul>
     *     <li>无任何记录 → 插入新条目；</li>
     *     <li>已存在在售条目 → 数量合并（累加本次加购数量）；</li>
     *     <li>已存在逻辑删除条目 → 复活并重置数量（清空购物车后再次加购）。</li>
     * </ul>
     * 用 {@code IF(is_deleted = 0, ...)} 区分「合并」与「重置」，避免先查后写造成的丢失更新
     * （并发重复加购由唯一索引 + 单语句原子性兜底）。返回受影响行数。
     *
     * @param userId    买家用户ID
     * @param productId 商品ID
     * @param quantity  本次加购数量
     * @return 受影响行数
     */
    @Insert("INSERT INTO cart_items (user_id, product_id, quantity, is_deleted, created_at, updated_at) " +
            "VALUES (#{userId}, #{productId}, #{quantity}, 0, NOW(), NOW()) " +
            "ON DUPLICATE KEY UPDATE quantity = IF(is_deleted = 0, quantity + VALUES(quantity), VALUES(quantity)), " +
            "is_deleted = 0, updated_at = NOW()")
    int upsertByUserAndProduct(@Param("userId") BigInteger userId,
                               @Param("productId") BigInteger productId,
                               @Param("quantity") int quantity);
}
