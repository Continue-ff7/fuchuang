package com.fuchang.vo;

import com.fuchang.entity.Event;
import java.util.List;

/** 公开主页只返回展示字段，不传手机号、密码或交易信息。 */
public record ProfileVO(long id, String nickname, String role, String avatar, String city,
                        String bio, String cover, List<Event> events) {}
