package com.fuchang.service.impl;

import com.fuchang.common.BusinessException;
import com.fuchang.config.AuthProperties;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IRedisAuthService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class RedisAuthServiceImpl implements IRedisAuthService {
    private static final DefaultRedisScript<Long> REFRESH_PROFILE = longScript("refresh-profile.lua");

    /** 更新当前会话的展示字段，退出或过期后不能重新生成登录态。 */
    public void refreshProfile(String token, UserDTO user) {
        redis.execute(REFRESH_PROFILE, List.of(tokenKey(token)), Long.toString(user.id()),
                user.nickname(), user.avatar() == null ? "" : user.avatar());
    }

    private static final DefaultRedisScript<Long> ISSUE_CODE = longScript("issue-code.lua");
    private static final DefaultRedisScript<Long> CONSUME_CODE = longScript("consume-code.lua");
    private static final DefaultRedisScript<Long> DISCARD_CODE = longScript("discard-code.lua");
    private static final DefaultRedisScript<Long> CREATE_SESSION = longScript("create-session.lua");
    private static final DefaultRedisScript<List> READ_SESSION = script("read-session.lua", List.class);

    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    public RedisAuthServiceImpl(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /** 通过 Lua 原子检查发送间隔、手机号和 IP 次数，并写入验证码及 TTL。 */
    @Override
    public void issueCode(String phone, String clientIp, String code) {
        String prefix = properties.getKeyPrefix();
        List<String> keys = List.of(codeKey(phone), cooldownKey(phone),
                prefix + "send:phone:" + phone, prefix + "send:ip:" + hash(clientIp));
        Long result = redis.execute(ISSUE_CODE, keys, code,
                String.valueOf(properties.getCodeTtlSeconds()), String.valueOf(properties.getResendSeconds()),
                String.valueOf(properties.getPhoneDailyMaxSends()), String.valueOf(properties.getIpMaxSends()),
                String.valueOf(properties.getIpWindowSeconds()));
        if (result == null) throw new IllegalStateException("Redis 验证码脚本没有返回结果");
        switch (result.intValue()) {
            case 0 -> { }
            case 1 -> throw new BusinessException(429, "验证码发送过于频繁，请稍后再试");
            case 2 -> throw new BusinessException(429, "该手机号已达到 24 小时发送上限");
            case 3 -> throw new BusinessException(429, "当前网络发送过于频繁，请稍后再试");
            default -> throw new IllegalStateException("未知验证码发送状态");
        }
    }

    /** 短信通道失败时，仅清理仍属于本次发送的验证码与冷却标记。 */
    @Override
    public void discardCode(String phone, String code) {
        redis.execute(DISCARD_CODE, List.of(codeKey(phone), cooldownKey(phone)), code);
    }

    /** 原子校验并消费验证码；错误增加次数，成功或超限时删除验证码。 */
    @Override
    public void consumeCode(String phone, String code) {
        Long result = redis.execute(CONSUME_CODE, List.of(codeKey(phone)), code,
                String.valueOf(properties.getMaxCodeAttempts()));
        if (result == null) throw new IllegalStateException("Redis 验证码脚本没有返回结果");
        switch (result.intValue()) {
            case 0 -> { }
            case 1 -> throw new BusinessException(400, "验证码已过期或已使用，请重新获取");
            case 2 -> throw new BusinessException(400, "验证码错误");
            case 3 -> throw new BusinessException(429, "验证码错误次数过多，请重新获取");
            default -> throw new IllegalStateException("未知验证码校验状态");
        }
    }

    /** 生成 64 位随机 Token，将不含密码的用户信息写入 Redis Hash 并设置 TTL。 */
    @Override
    public String createToken(UserDTO user) {
        String token = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        redis.execute(CREATE_SESSION, List.of(tokenKey(token)), String.valueOf(user.id()), user.phone(),
                user.nickname(), user.role(), user.avatar() == null ? "" : user.avatar(), tokenTtlSeconds());
        return token;
    }

    /** 校验 Token 格式，读取登录 Hash 并续期；记录不存在时返回 null。 */
    @Override
    public UserDTO getUserAndRefresh(String token) {
        if (token == null || !token.matches("[a-f0-9]{64}")) return null;
        List<?> fields = redis.execute(READ_SESSION, List.of(tokenKey(token)), tokenTtlSeconds());
        if (fields == null || fields.isEmpty()) return null;
        Map<String, String> user = new HashMap<>();
        for (int index = 0; index + 1 < fields.size(); index += 2) {
            user.put(fields.get(index).toString(), fields.get(index + 1).toString());
        }
        String avatar = user.get("avatar");
        return new UserDTO(Long.parseLong(user.get("id")), user.get("phone"), user.get("nickname"),
                user.get("role"), avatar == null || avatar.isBlank() ? null : avatar);
    }

    /** 被动连接、心跳和未读同步只读会话，不给后台页面无限续期。 */
    @Override
    public UserDTO peek(String token) {
        if (token == null || !token.matches("[a-f0-9]{64}")) return null;
        Map<String,String> fields = redis.<String,String>opsForHash().entries(tokenKey(token));
        if (fields.isEmpty()) return null;
        return new UserDTO(Long.parseLong(fields.get("id")), fields.get("phone"),
                fields.get("nickname"), fields.get("role"), fields.get("avatar"));
    }

    /** 删除指定 Token 的 Redis 登录记录，使其立即失效。 */
    @Override
    public void removeToken(String token) {
        if (token != null && token.matches("[a-f0-9]{64}")) redis.delete(tokenKey(token));
    }

    /** 生成按手机号区分的验证码 Hash Key。 */
    private String codeKey(String phone) {
        return properties.getKeyPrefix() + "code:" + phone;
    }

    /** 生成按手机号区分的发送冷却 Key。 */
    private String cooldownKey(String phone) {
        return properties.getKeyPrefix() + "cooldown:" + phone;
    }

    /** 生成随机 Token 对应的登录 Hash Key。 */
    private String tokenKey(String token) {
        return properties.getKeyPrefix() + "token:" + token;
    }

    /** 将配置的登录有效分钟数转换为秒，作为 Lua 参数。 */
    private String tokenTtlSeconds() {
        return String.valueOf(properties.getTokenTtlMinutes() * 60L);
    }

    /** 加载返回 Long 状态码的 Lua 脚本。 */
    private static DefaultRedisScript<Long> longScript(String filename) {
        return script(filename, Long.class);
    }

    /** 从 classpath 加载 Lua，并声明脚本执行结果类型。 */
    private static <T> DefaultRedisScript<T> script(String filename, Class<T> resultType) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("lua/" + filename));
        script.setResultType(resultType);
        return script;
    }

    /** 计算来源 IP 的 SHA-256 摘要，作为 IP 限流 Key 的一部分。 */
    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
