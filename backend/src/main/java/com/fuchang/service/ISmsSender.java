package com.fuchang.service;



/** 短信通道适配点。开发环境输出日志，真实供应商需实现本接口。 */
public interface ISmsSender {
    /** 开发短信通道：只在控制台打印验证码，不向手机发送真实短信。 */
    void sendLoginCode(String phone, String code);
    /** 返回前端应展示的验证码获取方式说明。 */
    String deliveryHint();
}
