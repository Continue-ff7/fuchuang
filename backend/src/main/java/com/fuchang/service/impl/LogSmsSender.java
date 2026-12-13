package com.fuchang.service.impl;

import com.fuchang.service.ISmsSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "log", matchIfMissing = true)
public class LogSmsSender implements ISmsSender {
    private static final Logger LOG = LoggerFactory.getLogger(LogSmsSender.class);

    /** 开发短信通道：只在控制台打印验证码，不向手机发送真实短信。 */
    @Override
    public void sendLoginCode(String phone, String code) {
        LOG.info("[开发短信模式] 手机号 {}，登录验证码 {}。此模式不发送真实短信。", phone, code);
    }

    /** 返回前端应展示的验证码获取方式说明。 */
    @Override
    public String deliveryHint() {
        return "开发短信模式：请在后端控制台查看验证码";
    }
}
