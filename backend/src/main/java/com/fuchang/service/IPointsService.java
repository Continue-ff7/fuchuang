package com.fuchang.service;

import com.fuchang.vo.PointsVO;
import java.time.LocalDate;

public interface IPointsService {
    int sign(long userId);
    PointsVO overview(long userId, LocalDate before);
}
