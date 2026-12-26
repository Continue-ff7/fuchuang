package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDate;
import lombok.Data;

@Data
@TableName("fc_user_sign")
public class UserSign {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private LocalDate signDate;
}
