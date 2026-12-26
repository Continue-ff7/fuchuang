package com.fuchang.vo;

import com.fuchang.entity.EarlyRequest;
import lombok.Value;

@Value
public class EarlyResult {
    String id;
    String state;
    String orderId;
    String reason;

    public static EarlyResult from(EarlyRequest row) {
        return new EarlyResult(row.getId(), row.getState(), row.getOrderId(), row.getReason());
    }
}
