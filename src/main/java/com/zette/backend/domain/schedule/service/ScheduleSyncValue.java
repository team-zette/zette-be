package com.zette.backend.domain.schedule.service;

import java.util.Objects;

/**
 * 반영 대기 변경에서 비교·저장하는 일정 값. 날짜는 일정 조회 응답과 같은 모양이다
 * (종일이면 {@code YYYY-MM-DD}, 아니면 +09:00 시각).
 *
 * @param type {@code PERIOD} 또는 {@code DEADLINE}
 */
public record ScheduleSyncValue(String type, String name, String startDate, String endDate, String deadline) {

    /** 이름은 빼고 종류·날짜만 같은지. */
    public boolean sameDates(ScheduleSyncValue other) {
        return type.equals(other.type)
                && Objects.equals(startDate, other.startDate)
                && Objects.equals(endDate, other.endDate)
                && Objects.equals(deadline, other.deadline);
    }

    public ScheduleSyncValue withName(String newName) {
        return new ScheduleSyncValue(type, newName, startDate, endDate, deadline);
    }
}
