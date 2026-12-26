package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("fc_profile")
public class Profile {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private String city;
    private String bio;
    private String cover;
}
