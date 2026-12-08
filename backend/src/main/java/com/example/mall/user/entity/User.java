package com.example.mall.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户表实体类 —— 一个类对应一张表，字段对应列。
 *
 * 【MyBatis-Plus 和你学的 MyBatis 的关系】
 *   MyBatis：实体类 + Mapper接口 + XML（SQL 手写）
 *   MyBatis-Plus：在上面基础上加了两个"约定"——
 *     1. 类上的 @TableName("user") 声明对应哪张表
 *     2. 单表 CRUD 不用写 SQL：BaseMapper<User> 白送
 *   复杂 SQL 照样能写（XML 或注解都行），所以它是 MyBatis 的"增强"，不是替换。
 *
 * 为什么字段名是驼峰 createdAt 而表里是 created_at？
 *   application.yml 里 map-underscore-to-camel-case: true 自动映射（下划线↔驼峰）。
 */
@Data
@TableName("user")   // 省略的话默认按类名找表（User → user），显式写出来更清楚
public class User {

    /** 主键自增（id-type: auto，由数据库生成） */
    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    /** BCrypt 加密后的密码，永远不发给前端（UserVO 里没有它） */
    private String password;

    private String nickname;
    private String phone;
    private String avatar;

    /** 0=普通用户 1=管理员 */
    private Integer role;

    /** 0=禁用 1=正常 */
    private Integer status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
