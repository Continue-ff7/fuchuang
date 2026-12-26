package com.fuchang.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 编辑回显附带时间编辑权限提示；提交时后端仍会重新检查订单与状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class EventEditVO extends EventVO {
    private boolean scheduleEditable;
    private String scheduleEditReason;
}
