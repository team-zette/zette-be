package com.zette.backend.domain.schedule.service;

/** 분석 항목으로 만든 일정과 지금 값. */
public record ScheduleSyncTarget(long scheduleId, ScheduleSyncValue value) {
}
