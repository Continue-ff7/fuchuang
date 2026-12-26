package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;

/** 数据库表 fc_user 对应的实体。 */
@Data
@TableName("fc_user")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    // 只能在关注事务中显式递增，避免编辑资料时把旧版本写回。
    @JsonIgnore
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Long followVersion;
    private String phone;
    private String nickname;
    @JsonIgnore
    private String passwordHash;
    private String avatar;
    private String role;
    private LocalDateTime createdAt;
}
