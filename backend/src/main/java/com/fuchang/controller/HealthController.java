package com.fuchang.controller;

import com.fuchang.dto.Result;
import com.fuchang.vo.HealthVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    /** 返回应用健康信息，用于确认后端接口已启动。 */
    @GetMapping("/api/health")
    public Result<HealthVO> health() {
        return Result.ok(new HealthVO("UP", "fuchang"));
    }
}
