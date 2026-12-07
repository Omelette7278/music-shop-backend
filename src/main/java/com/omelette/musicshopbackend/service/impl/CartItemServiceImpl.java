package com.omelette.musicshopbackend.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.constant.ErrCode;
import com.omelette.musicshopbackend.constant.ProductState;
import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.dto.CartAddRequest;
import com.omelette.musicshopbackend.dto.CartUpdateRequest;
import com.omelette.musicshopbackend.mapper.CartItemMapper;
import com.omelette.musicshopbackend.service.CartItemService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.vo.CartItemVO;
import com.omelette.musicshopbackend.vo.CartVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 针对表【cartItem(购物车条目表)】的数据库操作Service实现，承载购物车业务逻辑。
 *
 * <p>加购通过 {@code ON DUPLICATE KEY UPDATE} 原子 upsert 合并/复活条目，避免并发重复加购
 * 的丢失更新；库存校验为软校验（仅拦截明显超库存的加购，真正防超卖由付款接口兜底，见 CLAUDE.md §3.5）。
 * 归属校验（仅本人条目）在 Service 层完成，失败抛出对应业务码。
 */
@Service
public class CartItemServiceImpl extends ServiceImpl<CartItemMapper, CartItem>
    implements CartItemService {

    /** 商品业务服务（查询商品信息与库存） */
    @Autowired
    private ProductService productService;

    /** 购物车空列表的初始总金额（两位小数，保证金额格式一致） */
    private static final String ZERO_AMOUNT = "0.00";

    /**
     * 查看购物车：聚合商品信息、库存、小计与合计。
     *
     * @param userId 当前登录用户ID
     * @return 购物车视图（条目列表 + 总数量 + 总金额）
     */
    @Override
    public CartVO getCart(BigInteger userId) {
        // 按条目 id 升序读取，保证展示顺序稳定；is_deleted 已由 @TableLogic 自动过滤
        List<CartItem> items = list(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .orderByAsc(CartItem::getId));
        if (items.isEmpty()) {
            return emptyCart();
        }

        // 批量查询商品，聚合标题/艺术家/封面/单价/库存
        Set<BigInteger> productIds = items.stream()
                .map(CartItem::getProductId)
                .collect(Collectors.toSet());
        Map<BigInteger, Product> productMap = productService.listByIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<CartItemVO> itemVOs = new ArrayList<>();
        int totalQuantity = 0;
        BigDecimal totalAmount = new BigDecimal(ZERO_AMOUNT);
        for (CartItem item : items) {
            Product product = productMap.get(item.getProductId());
            // 商品已逻辑删除：购物车展示时跳过，避免返回无法渲染的空字段（正常业务下不会发生）
            if (product == null) {
                continue;
            }
            BigDecimal price = product.getPrice() == null ? BigDecimal.ZERO : product.getPrice();
            BigDecimal subtotal = price.multiply(BigDecimal.valueOf(item.getQuantity()));

            CartItemVO vo = CartItemVO.from(item, product);
            vo.setSubtotal(subtotal.toPlainString());
            itemVOs.add(vo);

            totalQuantity += item.getQuantity();
            totalAmount = totalAmount.add(subtotal);
        }

        CartVO cart = new CartVO();
        cart.setItems(itemVOs);
        cart.setTotalQuantity(totalQuantity);
        cart.setTotalAmount(totalAmount.toPlainString());
        return cart;
    }

    /**
     * 加入购物车：同一用户对同一商品仅一条记录，重复加购数量合并，合并后超库存返回 40902。
     *
     * @param userId  当前登录用户ID
     * @param request 加购请求参数（商品ID + 数量）
     * @return 加购后的完整购物车
     */
    @Override
    public CartVO addItem(BigInteger userId, CartAddRequest request) {
        if (request.getProductId() == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "商品ID不能为空");
        }
        int addQuantity = requirePositiveQuantity(request.getQuantity());

        // 仅允许加购在售商品
        Product product = requireOnSaleProduct(request.getProductId());

        // 读取当前在售条目数量，用于软校验「合并后数量 ≤ 库存」（真正防超卖由付款接口兜底）
        CartItem existing = getOne(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId)
                .eq(CartItem::getProductId, request.getProductId()), false);
        int currentQuantity = existing == null ? 0 : existing.getQuantity();
        int mergedQuantity = currentQuantity + addQuantity;
        checkStock(product, mergedQuantity);

        // 原子 upsert：无记录插入、在售合并、逻辑删除复活；并发重复加购由唯一索引 + 单语句原子性兜底
        baseMapper.upsertByUserAndProduct(userId, request.getProductId(), addQuantity);

        return getCart(userId);
    }

    /**
     * 修改购物车条目数量（仅本人条目，数量须 ≤ 当前库存）。
     *
     * @param userId     当前登录用户ID
     * @param cartItemId 购物车条目ID
     * @param request    目标数量请求参数
     * @return 更新后的完整购物车
     */
    @Override
    public CartVO updateItem(BigInteger userId, BigInteger cartItemId, CartUpdateRequest request) {
        int quantity = requirePositiveQuantity(request.getQuantity());

        CartItem item = requireOwnedCartItem(userId, cartItemId);

        // 软校验：数量不能超过商品当前库存；商品已删除则视为不可继续修改
        Product product = productService.getById(item.getProductId());
        if (product == null) {
            throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
        }
        checkStock(product, quantity);

        LambdaUpdateWrapper<CartItem> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(CartItem::getId, cartItemId).set(CartItem::getQuantity, quantity);
        update(wrapper);

        return getCart(userId);
    }

    /**
     * 删除购物车条目（仅本人条目，逻辑删除）。
     *
     * @param userId     当前登录用户ID
     * @param cartItemId 购物车条目ID
     */
    @Override
    public void removeItem(BigInteger userId, BigInteger cartItemId) {
        CartItem item = requireOwnedCartItem(userId, cartItemId);
        // @TableLogic 逻辑删除，物理行保留（用于再次加购时复活复用）
        removeById(item.getId());
    }

    /**
     * 校验数量必须为正整数，失败抛出 {@code 40001}。
     *
     * @param quantity 数量
     * @return 校验通过的数量
     */
    private int requirePositiveQuantity(Integer quantity) {
        if (quantity == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "数量不能为空");
        }
        if (quantity < 1) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "数量至少为 1");
        }
        return quantity;
    }

    /**
     * 查询在售商品，不存在或已下架返回 {@code 40401}。
     *
     * @param productId 商品ID
     * @return 在售商品实体
     */
    private Product requireOnSaleProduct(BigInteger productId) {
        Product product = productService.getById(productId);
        if (product == null || !ProductState.STATUS_ON_SALE.equals(product.getStatus())) {
            throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
        }
        return product;
    }

    /**
     * 查询购物车条目并校验归属（仅本人条目可见），不存在或非本人返回 {@code 40400}。
     *
     * @param userId     当前登录用户ID
     * @param cartItemId 购物车条目ID
     * @return 购物车条目实体
     */
    private CartItem requireOwnedCartItem(BigInteger userId, BigInteger cartItemId) {
        CartItem item = getById(cartItemId);
        if (item == null || !userId.equals(item.getUserId())) {
            throw new BusinessException(ErrCode.CODE_NOT_FOUND, "购物车条目不存在");
        }
        return item;
    }

    /**
     * 软校验库存：数量不能超过商品当前库存，否则返回 {@code 40902}。
     *
     * @param product  商品实体
     * @param quantity 目标数量
     */
    private void checkStock(Product product, int quantity) {
        if (product == null || product.getStock() == null || quantity > product.getStock()) {
            throw new BusinessException(ErrCode.CODE_STOCK_NOT_ENOUGH, "库存不足");
        }
    }

    /**
     * 构造空购物车视图。
     *
     * @return 空购物车（条目为空、总数量 0、总金额 0.00）
     */
    private CartVO emptyCart() {
        CartVO cart = new CartVO();
        cart.setItems(new ArrayList<>());
        cart.setTotalQuantity(0);
        cart.setTotalAmount(ZERO_AMOUNT);
        return cart;
    }
}
