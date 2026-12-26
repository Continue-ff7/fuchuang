package com.fuchang.vo;

// 关系列表禁止返回手机号、密码等账号字段。
public record FollowCard(long id, String nickname, String avatar, String role) {}
