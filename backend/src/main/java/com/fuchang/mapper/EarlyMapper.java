package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.EarlyRequest;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface EarlyMapper extends BaseMapper<EarlyRequest> {
    /** 锁定申请，串行处理同一申请的重复投递与超时终止。 */
    EarlyRequest lock(String id);

    /** 统计活动内排队申请，保护正在处理的购票请求。 */
    int processing(long event);

    /** 查询已发布且未停售的秒杀票种，用于预热。 */
    List<Long> live(LocalDateTime now);

    /** 原子领取一次投递，更新重试次数及下次补发时间。 */
    int claim(String id, LocalDateTime now, LocalDateTime next);

    /** 通过有效资格查找用户当前申请，支持刷新恢复。 */
    EarlyRequest current(long ticket, long user);
}
