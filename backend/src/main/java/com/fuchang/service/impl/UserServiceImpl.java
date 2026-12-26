package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.config.AuthProperties;
import com.fuchang.dto.LoginFormDTO;
import com.fuchang.dto.RegisterFormDTO;
import com.fuchang.dto.SmsLoginDTO;
import com.fuchang.dto.UserDTO;
import com.fuchang.entity.User;
import com.fuchang.mapper.UserMapper;
import com.fuchang.service.IRedisAuthService;
import com.fuchang.service.ISmsSender;
import com.fuchang.service.IUserService;
import com.fuchang.service.FeedStreams;
import com.fuchang.vo.LoginVO;
import com.fuchang.vo.SmsCodeVO;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
    private static final Logger LOG = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private final IRedisAuthService redisAuthService;
    private final ISmsSender smsSender;
    private final AuthProperties authProperties;
    private final TransactionTemplate transactionTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final FeedStreams streams;
    public UserServiceImpl(IRedisAuthService redisAuthService, ISmsSender smsSender,
                           AuthProperties authProperties, PlatformTransactionManager transactionManager,
                           PasswordEncoder passwordEncoder, Clock clock, FeedStreams streams) {
        this.streams = streams;
        this.redisAuthService = redisAuthService;
        this.smsSender = smsSender;
        this.authProperties = authProperties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** 将普通用户和密码哈希写入 MySQL，事务提交后再创建 Redis 登录状态。 */
    @Override
    public LoginVO register(RegisterFormDTO request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(400, "密码 UTF-8 长度不能超过 72 字节");
        }
        User user = transactionTemplate.execute(status -> {
            if (lambdaQuery().eq(User::getPhone, request.phone()).one() != null) {
                throw new BusinessException(409, "手机号已注册");
            }
            User created = newUser(request.phone(), request.nickname(), request.password(), "USER");
            save(created);
            return created;
        });
        // 先提交 MySQL 用户，再写 Redis，避免数据库回滚后留下可用的登录态。
        return createSession(user);
    }

    /** 根据手机号查询账号并匹配密码哈希；验证通过后创建登录状态。 */
    @Override
    public LoginVO login(LoginFormDTO request) {
        User user = lambdaQuery().eq(User::getPhone, request.phone()).one();
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(401, "手机号或密码错误");
        }
        return createSession(user);
    }

    /** 提取不含密码的用户信息，生成 Redis Token 并组装登录响应。 */
    private LoginVO createSession(User user) {
        UserDTO currentUser = new UserDTO(user.getId(), user.getPhone(), user.getNickname(), user.getRole(), user.getAvatar());
        return new LoginVO(redisAuthService.createToken(currentUser), currentUser);
    }

    /** 根据随机 Token 读取 Redis 用户信息，并刷新登录有效期。 */
    @Override
    public UserDTO authenticate(String token) {
        return redisAuthService.getUserAndRefresh(token);
    }

    /** 从数据库重新校验角色，供关键业务方法防止越权调用。 */
    @Override
    public void requireRole(long userId, String role) {
        User user = getById(userId);
        if (user == null) {
            throw new BusinessException(401, "登录用户不存在");
        }
        if (!role.equals(user.getRole())) {
            throw new BusinessException(403, "当前账号没有操作权限");
        }
    }

    /** 删除当前 Token 的登录记录，不影响其他设备的 Token。 */
    @Override
    public void logout(String token) {
        redisAuthService.removeToken(token);
        streams.logout(token);
    }

    /** 生成六位验证码，先执行 Redis 限流，再调用短信通道；发送失败尝试清理。 */
    @Override
    public SmsCodeVO sendCode(String phone, String clientIp) {
        String code = String.format("%06d", RANDOM.nextInt(1000000));
        redisAuthService.issueCode(phone, clientIp, code);
        try {
            smsSender.sendLoginCode(phone, code);
        } catch (RuntimeException error) {
            try {
                redisAuthService.discardCode(phone, code);
            } catch (RuntimeException cleanupError) {
                LOG.warn("清理发送失败的验证码未成功，等待 TTL 过期", cleanupError);
            }
            throw new BusinessException(503, "短信发送失败，请稍后重试");
        }
        return new SmsCodeVO(authProperties.getResendSeconds(), authProperties.getCodeTtlSeconds(), smsSender.deliveryHint());
    }

    /**
     * 一次性消费验证码，查询或注册手机号对应用户，最后创建登录状态。
     * 新用户为普通用户且没有密码；已有账号保留原角色。
     */
    @Override
    public LoginVO smsLogin(SmsLoginDTO request) {
        redisAuthService.consumeCode(request.phone(), request.code());
        User user;
        try {
            user = transactionTemplate.execute(status -> {
                User existing = lambdaQuery().eq(User::getPhone, request.phone()).one();
                if (existing != null) return existing;
                User created = newUser(request.phone(), "赴场_" + UUID.randomUUID().toString().substring(0, 8), null, "USER");
                save(created);
                return created;
            });
        } catch (DuplicateKeyException error) {
            // 与密码注册并发时，以手机号唯一约束为准；短信已证明手机号归属。
            user = lambdaQuery().eq(User::getPhone, request.phone()).one();
            if (user == null) throw error;
        }
        return createSession(user);
    }

    /** 由可信业务代码创建指定角色账号，密码仍通过哈希保存。 */
    @Override
    public User createAccount(String phone, String nickname, String password, String role) {
        User user = newUser(phone, nickname, password, role);
        save(user);
        return user;
    }

    /** 组装用户实体并处理密码哈希；本方法不负责保存到数据库。 */
    private User newUser(String phone, String nickname, String password, String role) {
        User user = new User();
        user.setPhone(phone);
        user.setNickname(nickname);
        user.setPasswordHash(password == null ? null : passwordEncoder.encode(password));
        user.setRole(role);
        user.setCreatedAt(LocalDateTime.now(clock));
        return user;
    }

}
