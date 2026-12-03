package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.User;
import lombok.Data;

import java.math.BigInteger;

/**
 * 卖家摘要视图对象。
 *
 * <p>用于商品列表/详情中内嵌的卖家信息，仅暴露最小字段（id、昵称、头像占位），
 * 不包含 username、email 等敏感字段（CLAUDE.md §6.2）。
 */
@Data
public class SellerVO {

    /** 卖家用户ID */
    private BigInteger id;

    /** 卖家昵称 */
    private String nickname;

    /** 卖家头像占位（颜色/emoji） */
    private String avatar;

    /**
     * 将用户实体转换为卖家摘要视图对象。
     *
     * @param user 用户实体，可为 null
     * @return 卖家摘要；user 为 null 时返回 null
     */
    public static SellerVO from(User user) {
        if (user == null) {
            return null;
        }
        SellerVO vo = new SellerVO();
        vo.setId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setAvatar(user.getAvatar());
        return vo;
    }
}
