package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDate;
import lombok.Data;

@Data
@TableName("fc_point_account")
public class PointAccount {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private Long balance;
    private LocalDate lastSign;
    private Integer streak;
}
