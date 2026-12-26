package com.fuchang.vo;

import java.time.LocalDate;
import java.util.List;

public record PointsVO(LocalDate today, long balance, int streak, List<Integer> days,
                       List<Reward> records, boolean more) {
    public record Reward(LocalDate date, int points, int bonus) {}
}
