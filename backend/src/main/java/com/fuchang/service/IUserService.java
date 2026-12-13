package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.dto.LoginFormDTO;
import com.fuchang.dto.RegisterFormDTO;
import com.fuchang.dto.SmsLoginDTO;
import com.fuchang.dto.UserDTO;
import com.fuchang.entity.User;
import com.fuchang.vo.LoginVO;
import com.fuchang.vo.SmsCodeVO;

public interface IUserService extends IService<User> {
    /** 将普通用户和密码哈希写入 MySQL，事务提交后再创建 Redis 登录状态。 */
    LoginVO register(RegisterFormDTO request);
    /** 根据手机号查询账号并匹配密码哈希；验证通过后创建登录状态。 */
    LoginVO login(LoginFormDTO request);
    /** 生成六位验证码，先执行 Redis 限流，再调用短信通道；发送失败尝试清理。 */
    SmsCodeVO sendCode(String phone, String clientIp);
    /**
     * 一次性消费验证码，查询或注册手机号对应用户，最后创建登录状态。
     * 新用户为普通用户且没有密码；已有账号保留原角色。
     */
    LoginVO smsLogin(SmsLoginDTO request);
    /** 根据随机 Token 读取 Redis 用户信息，并刷新登录有效期。 */
    UserDTO authenticate(String token);
    /** 从数据库重新校验角色，供关键业务方法防止越权调用。 */
    void requireRole(long userId, String role);
    /** 删除当前 Token 的登录记录，不影响其他设备的 Token。 */
    void logout(String token);
    /** 为演示初始化创建指定角色账号，密码仍通过哈希保存。 */
    User createDemoUser(String phone, String nickname, String password, String role);
}
