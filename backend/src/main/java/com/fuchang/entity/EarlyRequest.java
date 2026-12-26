package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("fc_early_request")
public class EarlyRequest {
    // 必须在预扣之前确定，同一个请求重试时保持不变。
    @TableId(type = IdType.INPUT)
    private String id;
    private long userId;
    private long ticketTypeId;
    private String state;
    private String orderId;
    private String reason;
    private LocalDateTime createdAt;
    private LocalDateTime nextSend;
    private int attempts;
    private int releaseDue;
}
