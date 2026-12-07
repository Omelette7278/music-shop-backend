package com.omelette.musicshopbackend.service;


import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.dto.CartAddRequest;
import com.omelette.musicshopbackend.dto.CartUpdateRequest;
import com.omelette.musicshopbackend.vo.CartVO;

import java.math.BigInteger;

/**
* @author 20532
* @description 针对表【cartItem(购物车条目表)】的数据库操作Service，并承载购物车业务逻辑。
*
* <p>购物车查看、加购、改数量、删除的业务逻辑均在此完成，控制器仅负责读取登录用户并转发。
* 加购通过原子 upsert 合并/复活条目，库存校验为软校验（真正防超卖由付款接口兜底，CLAUDE.md §3.4）。
*/
public interface CartItemService extends IService<CartItem> {

    /**
     * 查看购物车：聚合商品信息、库存、小计与合计。
     *
     * @param userId 当前登录用户ID
     * @return 购物车视图（条目列表 + 总数量 + 总金额）
     */
    CartVO getCart(BigInteger userId);

    /**
     * 加入购物车：同一用户对同一商品仅一条记录，重复加购数量合并，合并后超库存返回 40902。
     *
     * @param userId  当前登录用户ID
     * @param request 加购请求参数（商品ID + 数量）
     * @return 加购后的完整购物车
     */
    CartVO addItem(BigInteger userId, CartAddRequest request);

    /**
     * 修改购物车条目数量（仅本人条目，数量须 ≤ 当前库存）。
     *
     * @param userId     当前登录用户ID
     * @param cartItemId 购物车条目ID
     * @param request    目标数量请求参数
     * @return 更新后的完整购物车
     */
    CartVO updateItem(BigInteger userId, BigInteger cartItemId, CartUpdateRequest request);

    /**
     * 删除购物车条目（仅本人条目，逻辑删除）。
     *
     * @param userId     当前登录用户ID
     * @param cartItemId 购物车条目ID
     */
    void removeItem(BigInteger userId, BigInteger cartItemId);
}
