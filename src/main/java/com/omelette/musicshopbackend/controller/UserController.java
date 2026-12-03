package com.omelette.musicshopbackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.UpdateProfileRequest;
import com.omelette.musicshopbackend.mapper.ProductMapper;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.ProductVO;
import com.omelette.musicshopbackend.vo.SelfVO;
import com.omelette.musicshopbackend.vo.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 用户个人主页控制器，提供三个接口：
 * <ul>
 *     <li>{@code GET /users/{id}} —— 用户公开主页（基础资料）</li>
 *     <li>{@code GET /users/{id}/products} —— 某用户在售商品列表（分页）</li>
 *     <li>{@code PUT /users/me} —— 编辑本人资料（登录）</li>
 * </ul>
 */
@RestController
@RequestMapping("/users")
public class UserController {

    /** 用户不存在业务码（40400 / 100 -> HTTP 404） */
    private static final int CODE_USER_NOT_FOUND = 40400;

    /** 参数错误业务码（40001 / 100 -> HTTP 400） */
    private static final int CODE_BAD_REQUEST = 40001;

    /** 未登录或会话已过期业务码（40100 / 100 -> HTTP 401） */
    private static final int CODE_UNAUTHORIZED = 40100;

    /** 昵称最大长度，与 users 表 nickname 列定义保持一致 */
    private static final int NICKNAME_MAX_LENGTH = 32;

    /** 简介最大长度，与 users 表 bio 列定义保持一致 */
    private static final int BIO_MAX_LENGTH = 255;

    /** 头像最大长度，与 users 表 avatar 列定义保持一致 */
    private static final int AVATAR_MAX_LENGTH = 32;

    /** 每页条数上限，与分页约定 CLAUDE.md §1.3 保持一致 */
    private static final int MAX_PAGE_SIZE = 24;

    /** 商品状态：在售 */
    private static final String STATUS_ON_SALE = "ON_SALE";

    /** 用户业务服务 */
    @Autowired
    private UserService userService;

    /** 商品数据访问接口 */
    @Autowired
    private ProductMapper productMapper;

    /**
     * 查询用户公开主页。
     *
     * @param id 用户ID
     * @return 不含 email/passwordHash 等敏感字段的公开资料
     */
    @GetMapping("/{id}")
    public Response<UserVO> getUser(@PathVariable BigInteger id) {
        User user = userService.getById(id);
        if (user == null) {
            throw new BusinessException(CODE_USER_NOT_FOUND, "用户不存在");
        }
        return Response.ok(UserVO.from(user));
    }

    /**
     * 查询某用户的商品列表（分页）。
     *
     * <p>本人（当前登录用户）查看自己时返回全部商品（含已下架 {@code OFF_SHELF}，在售优先），
     * 供「我的商品」重新上/下架；他人或游客仅返回 {@code ON_SALE} 在售商品。
     *
     * @param id       卖家用户ID
     * @param page     页码，从 1 开始，默认 1
     * @param pageSize 每页条数，范围 [1, 24]，默认 12
     * @param request  当前请求，用于读取登录态（不新建 session）
     * @return 分页后的商品公开信息列表
     */
    @GetMapping("/{id}/products")
    public Response<PageResult<ProductVO>> getUserProducts(
            @PathVariable BigInteger id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize,
            HttpServletRequest request) {
        // 分页参数归一化：page 最小为 1，pageSize 限制在 [1, 24]
        int currentPage = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);

        // 被查看的用户不存在时返回 404，与 GET /users/{id} 行为保持一致
        if (userService.getById(id) == null) {
            throw new BusinessException(CODE_USER_NOT_FOUND, "用户不存在");
        }

        // 判断当前登录用户是否在查看自己；使用 getSession(false) 避免为匿名请求新建 session
        HttpSession session = request.getSession(false);
        BigInteger sessionUserId = session == null ? null
                : (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        boolean self = sessionUserId != null && sessionUserId.equals(id);

        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Product::getSellerId, id);
        if (self) {
            // 本人查看：返回全部商品（含 OFF_SHELF），在售优先，其次按创建时间倒序
            wrapper.last("ORDER BY (status = 'ON_SALE') DESC, created_at DESC");
        } else {
            // 他人或游客：仅返回在售商品，按创建时间倒序
            wrapper.eq(Product::getStatus, STATUS_ON_SALE)
                    .orderByDesc(Product::getCreatedAt);
        }

        // 分页查询；is_deleted 已由 @TableLogic 自动过滤
        Page<Product> pageParam = new Page<>(currentPage, size);
        IPage<Product> result = productMapper.selectPage(pageParam, wrapper);

        List<ProductVO> list = result.getRecords().stream()
                .map(ProductVO::from)
                .collect(Collectors.toList());
        return Response.ok(PageResult.of(list, result.getTotal(), currentPage, size));
    }

    /**
     * 编辑本人资料。
     *
     * <p>仅允许修改昵称（必填）、简介（可选）、头像（可选）三个字段，服务端不触碰
     * {@code username}、{@code passwordHash}、{@code email}、{@code createdAt}、
     * {@code updatedAt}、{@code isDeleted} 等敏感数据。
     *
     * @param request 编辑资料请求参数
     * @param session 当前会话，用于获取登录用户ID
     * @return 更新后的本人完整信息（含 email）
     */
    @RequireLogin
    @PutMapping("/me")
    public Response<SelfVO> updateMe(@RequestBody UpdateProfileRequest request, HttpSession session) {
        // 拦截器已保证登录，session 中必然存在用户 ID
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        User user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException(CODE_UNAUTHORIZED, "未登录或会话已过期");
        }

        // 昵称必填，去除首尾空白后校验长度
        String nickname = trimToNull(request.getNickname());
        if (nickname == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "昵称不能为空");
        }
        if (nickname.length() > NICKNAME_MAX_LENGTH) {
            throw new BusinessException(CODE_BAD_REQUEST, "昵称长度不能超过 " + NICKNAME_MAX_LENGTH + " 个字符");
        }

        // bio 可选：未提供（null）保持不变；提供则校验并更新，空串视为清空（置 null）
        String rawBio = request.getBio();
        boolean bioProvided = rawBio != null;
        String bio = null;
        if (bioProvided) {
            String trimmedBio = rawBio.trim();
            if (trimmedBio.length() > BIO_MAX_LENGTH) {
                throw new BusinessException(CODE_BAD_REQUEST, "简介长度不能超过 " + BIO_MAX_LENGTH + " 个字符");
            }
            bio = trimmedBio.isEmpty() ? null : trimmedBio;
        }

        // avatar 可选：未提供或空串保持不变；提供则校验并更新
        String avatar = trimToNull(request.getAvatar());
        if (avatar != null && avatar.length() > AVATAR_MAX_LENGTH) {
            throw new BusinessException(CODE_BAD_REQUEST, "头像长度不能超过 " + AVATAR_MAX_LENGTH + " 个字符");
        }

        // 仅更新昵称/简介/头像三个字段，其余字段一律不写入（满足最小暴露与不可改约束）
        LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(User::getId, userId)
                .set(User::getNickname, nickname);
        if (bioProvided) {
            wrapper.set(User::getBio, bio);
        }
        if (avatar != null) {
            wrapper.set(User::getAvatar, avatar);
        }
        userService.update(wrapper);

        // 重新查询，返回更新后的本人完整信息
        User updated = userService.getById(userId);
        if (updated == null) {
            throw new BusinessException(CODE_UNAUTHORIZED, "未登录或会话已过期");
        }
        return Response.ok(SelfVO.from(updated));
    }

    /**
     * 去除字符串首尾空白，空白字符串返回 null。
     */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
