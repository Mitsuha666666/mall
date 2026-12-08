package com.example.mall.user.dto;

import lombok.Data;

/**
 * 返回给前端的用户视图（VO = View Object）。
 *
 * 为什么不用 User 实体直接返回？——【脱敏】
 *   实体里有 password（哪怕加密过也绝不出门）、status 等内部字段。
 *   VO 只放前端需要的字段，从源头杜绝"接口把密码哈希泄露出去"这类安全事故。
 *   面试说"接口返回做了脱敏"，就是指这种做法。
 */
@Data
public class UserVO {
    private Long id;
    private String username;
    private String nickname;
    private String phone;
    private String avatar;
    private Integer role;
}
