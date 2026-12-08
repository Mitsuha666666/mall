package com.example.mall.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.user.entity.User;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表 Mapper —— 【重点看这里】MyBatis-Plus 的核心省力点。
 *
 * 你学的 MyBatis 要写：接口方法 + XML 里的 <select id="findById">...</select>
 * MyBatis-Plus：继承 BaseMapper<User>，以下方法【全部白送】：
 *
 *   insert(User)                 新增（自增 id 回填到对象）
 *   deleteById(id)               按主键删
 *   updateById(User)             按主键改（null 字段不更新）
 *   selectById(id)               按主键查一个
 *   selectOne(wrapper)           按条件查一个（如：按用户名查）
 *   selectCount(wrapper)         按条件计数（如：查重）
 *   selectList(wrapper)          按条件查列表
 *   selectPage(page, wrapper)    分页查询（Phase 2 商品列表用）
 *
 * wrapper = 条件构造器，代码里看 UserService 的 LambdaQueryWrapper 用法。
 * 复杂 SQL（多表连查）还是老办法：写 XML 或 @Select 注解 —— 两者可以共存。
 */
@Mapper   // 标记这是 MyBatis 的 Mapper 接口，启动时自动注册（也可以在启动类用 @MapperScan 批量扫）
public interface UserMapper extends BaseMapper<User> {
    // 单表 CRUD 一行不用写 —— 这就是全部代码
}
