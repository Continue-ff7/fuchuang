package com.fuchang.service;

import com.fuchang.dto.UserDTO;

public interface IRedisAuthService {
    void refreshProfile(String token, UserDTO user);
    /** 通过 Lua 原子检查发送间隔、手机号和 IP 次数，并写入验证码及 TTL。 */
    void issueCode(String phone, String clientIp, String code);
    /** 短信通道失败时，仅清理仍属于本次发送的验证码与冷却标记。 */
    void discardCode(String phone, String code);
    /** 原子校验并消费验证码；错误增加次数，成功或超限时删除验证码。 */
    void consumeCode(String phone, String code);
    /** 生成 64 位随机 Token，将不含密码的用户信息写入 Redis Hash 并设置 TTL。 */
    String createToken(UserDTO user);
    /** 只读会话，后台提醒不续期。 */
    UserDTO peek(String token);
    /** 读取登录 Hash 并刷新 TTL；Token 无效或登录记录过期时返回 null。 */
    UserDTO getUserAndRefresh(String token);
    /** 删除指定 Token 的 Redis 登录记录，使其立即失效。 */
    void removeToken(String token);
}
