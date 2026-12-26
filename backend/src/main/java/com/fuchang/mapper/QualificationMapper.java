package com.fuchang.mapper;

import com.fuchang.entity.EarlyRequest;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface QualificationMapper {
    /** 插入唯一购买资格，同一用户同一票种只能持有一份。 */
    void acquire(EarlyRequest row);
    /** 按原申请号释放，重复补偿不能误删新资格。 */
    int release(long ticket, long user, String id);
    /** 重建库存时查询有效资格和对应申请状态。 */
    List<EarlyRequest> active(long ticket);
}
