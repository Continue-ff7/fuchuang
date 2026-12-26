package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDate;
import lombok.Data;

@Data
@TableName("fc_point_record")
public class PointRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private LocalDate signDate;
    private Integer points;
    private Integer bonus;
}
