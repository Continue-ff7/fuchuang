package com.fuchang.service.impl;

import com.fuchang.service.IEarlyTransactionsService;
import com.fuchang.service.IEarlyStockService;
import org.springframework.dao.DuplicateKeyException;
import lombok.extern.slf4j.Slf4j;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.BookingDTO;
import com.fuchang.entity.EarlyRequest;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.service.IEarlyService;
import com.fuchang.vo.EarlyResult;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EarlyServiceImpl implements IEarlyService {
    private final IEarlyRequestService requests;
    private final IEarlyStockService stock;
    private final IEarlyTransactionsService transactions;

    /** 复用请求编号预扣库存；只有受理事务提交后才返回申请结果。 */
    @Override
    public EarlyResult submit(long user, BookingDTO input) {
        if (input.quantity() != 1) throw new BusinessException(400, "早鸟票限一张");
        long ticket = input.ticketTypeId();
        // 同一用户、票种和请求号始终生成同一申请 ID，网络重试可恢复原结果。
        String source = user + ":" + ticket + ":" + input.requestKey();
        String id = UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
        long code = stock.reserve(ticket, user, id);
        // -1 表示快照缺失，只预热重试一次，避免 Redis 异常时无限回源。
        if (code == -1) {
            stock.warm(ticket);
            code = stock.reserve(ticket, user, id);
        }
        // 另一个申请已占位，优先返回已有申请，不再插入新单。
        if (code == 2) {
            EarlyResult active = current(user, ticket);
            if (active != null) return active;
            throw new BusinessException(409, "已有请求正在提交，请稍后查看订单");
        }
        if (code == 3) throw new BusinessException(409, "尚未开售");
        if (code == 4) throw new BusinessException(409, "售票已结束");
        if (code == 5) throw new BusinessException(409, "早鸟票已抢完或正在确认");
        // 0 为首次预扣，1 为同一编号重试。两种情况都需向数据库确认受理结果。
        if (code != 0 && code != 1) throw new BusinessException(503, "早鸟库存暂不可用");
        try {
            EarlyResult result = transactions.accept(user, ticket, id);
            if ("FAILED".equals(result.getState()) || "CLOSED".equals(result.getState())) transactions.repair(ticket, user, id);
            try {
                // 只移除未确认集合中的记录，当前有效资格和库存占位继续保留。
                stock.confirmed(ticket + ":" + user + ":" + id);
            } catch (RuntimeException unavailable) {
                log.warn("已受理，待定时核对 id={}", id);
            }
            return result;
        } catch (RuntimeException error) {
            // 不直接 INCR。按数据库实际提交结果和名额归属处理。
            transactions.repair(ticket, user, id);
            if (error instanceof DuplicateKeyException) {
                EarlyResult active = current(user, ticket);
                if (active != null) return active;
            }
            throw error;
        }
    }

    /** 按申请号查询，并校验申请属于当前登录用户。 */
    @Override
    public EarlyResult result(long user, String id) {
        EarlyRequest row = requests.getById(id);
        if (row == null || row.getUserId() != user) throw new BusinessException(404, "申请不存在");
        return EarlyResult.from(row);
    }

    /** 按票种恢复当前资格，刷新页面无需重新抢购。 */
    @Override
    public EarlyResult current(long user, long ticket) {
        EarlyRequest row = requests.current(ticket, user);
        return row == null ? null : EarlyResult.from(row);
    }
}
