package com.example.mall.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 插件配置 —— 目前只装一个：分页插件。
 *
 * 【为什么必须配这个】
 *   selectPage() 不装插件也能跑，但它是"假分页"：把全表查出来在 JVM 内存里截取，
 *   数据量一大就 OOM，而且 total 是错的。
 *   装上插件后，它会【改写 SQL】——你调 selectPage 时它自动拼 LIMIT 0,10，
 *   并另外发一条 SELECT COUNT(*) 来算总数。这就是"真分页"。
 *
 * 一个 MybatisPlusInterceptor 可以装多个 InnerInterceptor（防全表更新、乐观锁…），
 * 以后要加就往里 addInnerInterceptor，这里先只装分页。
 */
@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // DbType.MYSQL：让插件按 MySQL 语法拼 LIMIT（不同数据库分页语法不同）
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
        pagination.setMaxLimit(100L);   // 单页上限保护：pageSize=99999 也只返回 100 条，防止一页拖垮数据库
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}
