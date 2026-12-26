package com.fuchang.service;

import com.fuchang.dto.BookingDTO;
import com.fuchang.vo.EarlyResult;

public interface IEarlyService {
    /** 复用请求编号预扣库存；只有受理事务提交后才返回申请结果。 */
    EarlyResult submit(long user, BookingDTO input);
    /** 按申请号查询，并校验申请属于当前登录用户。 */
    EarlyResult result(long user, String id);
    /** 按票种恢复当前资格，刷新页面无需重新抢购。 */
    EarlyResult current(long user, long ticket);
}
