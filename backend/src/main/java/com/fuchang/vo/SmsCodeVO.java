package com.fuchang.vo;



public record SmsCodeVO(int retryAfterSeconds, int expiresInSeconds, String message) {}
