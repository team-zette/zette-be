package com.zette.backend.domain.analysis.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * 문서 목록·체크리스트에 보여 줄 마감. 날짜만 있으면 {@code date}, 시각까지 있으면 {@code dateTime}을 쓴다.
 *
 * <p>분석 항목의 날짜는 일정 생성 코드({@code ScheduleService})와 같은 규칙으로 읽는다. 규칙이 다르면 목록의 마감과
 * 실제로 만들어지는 일정이 달라지므로, 한쪽을 바꾸면 다른 쪽도 같이 바꾼다.
 */
public record AnalysisDeadline(LocalDate date, OffsetDateTime dateTime, boolean confirmed) {

    static final ZoneId SERVICE_TIME_ZONE = ZoneId.of("Asia/Seoul");

    /** 일정을 만들 수 있는 날짜 종류 ({@code ScheduleService.isCreatableDateType}과 같음) */
    private static final Set<String> DATED_TYPES =
            Set.of("exact_date", "exact_datetime", "time_unspecified", "date_range", "open_ended");

    static AnalysisDeadline fromSchedule(Instant deadlineAt, boolean allDay) {
        return allDay
                ? new AnalysisDeadline(deadlineAt.atZone(SERVICE_TIME_ZONE).toLocalDate(), null, true)
                : new AnalysisDeadline(null, toServiceTime(deadlineAt), true);
    }

    /**
     * 최종 마감 항목의 구조화 값({@code dateType}, {@code startIso}, {@code endIso})에서 마감을 읽는다.
     * 기간({@code date_range})이면 끝 날짜를 쓰고, 날짜를 알 수 없는 종류면 비어 있다.
     */
    static Optional<AnalysisDeadline> fromNormalizedValue(JsonNode normalizedValue) {
        if (normalizedValue == null || !normalizedValue.isObject()) {
            return Optional.empty();
        }
        String dateType = text(normalizedValue, "dateType");
        // Set.of(...)는 null을 넣고 contains를 부르면 예외가 나므로 먼저 확인한다 (예: normalizedValue가 빈 객체).
        if (dateType == null || !DATED_TYPES.contains(dateType)) {
            return Optional.empty();
        }
        String value = text(normalizedValue, "date_range".equals(dateType) ? "endIso" : "startIso");
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            if (value.length() == 10) {
                return Optional.of(new AnalysisDeadline(LocalDate.parse(value), null, false));
            }
            return Optional.of(new AnalysisDeadline(null, toServiceTime(OffsetDateTime.parse(value).toInstant()), false));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /** 지나지 않은 마감 중 가장 가까운 것. 모두 지났으면 가장 최근에 지난 것. */
    static Optional<AnalysisDeadline> nearest(List<AnalysisDeadline> deadlines, Instant now) {
        Optional<AnalysisDeadline> upcoming = deadlines.stream()
                .filter(deadline -> !deadline.isPassed(now))
                .min(Comparator.comparing(AnalysisDeadline::instant));
        return upcoming.isPresent()
                ? upcoming
                : deadlines.stream().max(Comparator.comparing(AnalysisDeadline::instant));
    }

    public boolean hasTime() {
        return dateTime != null;
    }

    /** 날짜만 있는 마감은 그날이 끝날 때까지 지나지 않은 것으로 본다. */
    boolean isPassed(Instant now) {
        return hasTime()
                ? dateTime.toInstant().isBefore(now)
                : date.isBefore(now.atZone(SERVICE_TIME_ZONE).toLocalDate());
    }

    /** 정렬용 시각. 날짜만 있으면 그날 0시(한국 시간)다. */
    Instant instant() {
        return hasTime() ? dateTime.toInstant() : date.atStartOfDay(SERVICE_TIME_ZONE).toInstant();
    }

    /** {@code 2026-10-20} 또는 {@code 2026-10-09T18:00:00+09:00} */
    public String apiValue() {
        // OffsetDateTime.toString()은 0초면 초를 빼므로, 다른 시각 필드처럼 초까지 쓴다.
        return hasTime() ? DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(dateTime) : date.toString();
    }

    private static OffsetDateTime toServiceTime(Instant instant) {
        return instant.truncatedTo(ChronoUnit.SECONDS).atZone(SERVICE_TIME_ZONE).toOffsetDateTime();
    }

    private static String text(JsonNode node, String fieldName) {
        JsonNode value = node.get(fieldName);
        return value == null || !value.isString() ? null : value.asString();
    }
}
