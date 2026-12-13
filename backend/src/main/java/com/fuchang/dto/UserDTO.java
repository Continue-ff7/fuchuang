package com.fuchang.dto;



/** 已认证用户的安全信息，不包含密码和令牌。 */
public record UserDTO(long id, String phone, String nickname, String role, String avatar) {}
