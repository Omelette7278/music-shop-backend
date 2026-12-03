package com.omelette.musicshopbackend.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置。
 *
 * <p>注册分页插件，使 {@code IService.page} / {@code BaseMapper.selectPage} 等方法
 * 在生成 SQL 时自动追加 LIMIT 分页片段，支撑列表类接口的统一分页约定（CLAUDE.md §1.3）。
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * 分页插件：添加 MySQL 分页拦截器。
     *
     * @return MyBatis-Plus 拦截器链
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // MySQL 分页拦截器，自动识别方言并生成 LIMIT ?, ? 分页语句
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
