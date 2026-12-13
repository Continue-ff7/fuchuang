package com.fuchang.vo;

import com.fuchang.dto.UserDTO;

public record LoginVO(String token, UserDTO user) {}
