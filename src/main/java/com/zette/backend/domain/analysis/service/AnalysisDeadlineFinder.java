package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.entity.AnalysisFieldType;
import com.zette.backend.domain.analysis.entity.AnalysisItem;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisScheduleSummaryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 문서(분석 작업)별 마감을 찾는다. 내 문서 목록과 체크리스트가 같은 규칙을 쓴다.
 *
 * <p>일정으로 만든 마감이 있으면 그것을, 없으면 제외하지 않은 최종 마감 항목의 현재 값(수정값 우선)을 쓴다.
 * 여러 개면 지나지 않은 것 중 가장 가까운 것, 모두 지났으면 가장 최근에 지난 것이다.
 */
@Component
public class AnalysisDeadlineFinder {

    private final AnalysisItemRepository itemRepository;
    private final AnalysisScheduleSummaryRepository scheduleRepository;
    private final JsonMapper jsonMapper;

    public AnalysisDeadlineFinder(
            AnalysisItemRepository itemRepository,
            AnalysisScheduleSummaryRepository scheduleRepository,
            JsonMapper jsonMapper) {
        this.itemRepository = itemRepository;
        this.scheduleRepository = scheduleRepository;
        this.jsonMapper = jsonMapper;
    }

    /** @return 작업 ID별 마감. 마감이 없는 작업은 결과에 없다. */
    public Map<Long, AnalysisDeadline> findNearestByJob(Long userId, Instant now) {
        Map<Long, List<AnalysisDeadline>> confirmed = new HashMap<>();
        scheduleRepository.findDeadlines(userId).forEach(schedule -> confirmed
                .computeIfAbsent(schedule.jobId(), jobId -> new ArrayList<>())
                .add(AnalysisDeadline.fromSchedule(schedule.deadlineAt(), schedule.allDay())));

        Map<Long, List<AnalysisDeadline>> extracted = new HashMap<>();
        for (AnalysisItem item : itemRepository.findIncludedByUserIdAndFieldType(
                userId, AnalysisFieldType.FINAL_DEADLINE)) {
            AnalysisDeadline.fromNormalizedValue(currentNormalizedValue(item)).ifPresent(deadline -> extracted
                    .computeIfAbsent(item.getJobId(), jobId -> new ArrayList<>())
                    .add(deadline));
        }

        Map<Long, AnalysisDeadline> nearest = new HashMap<>();
        extracted.forEach((jobId, candidates) ->
                AnalysisDeadline.nearest(candidates, now).ifPresent(deadline -> nearest.put(jobId, deadline)));
        confirmed.forEach((jobId, candidates) ->
                AnalysisDeadline.nearest(candidates, now).ifPresent(deadline -> nearest.put(jobId, deadline)));
        return nearest;
    }

    /** 수정값이 있으면 수정값의 구조화 값, 없으면 AI 값. */
    private JsonNode currentNormalizedValue(AnalysisItem item) {
        if (item.getEditedValue() != null) {
            return jsonMapper.readTree(item.getEditedValue()).get("normalizedValue");
        }
        return item.getNormalizedValue() == null ? null : jsonMapper.readTree(item.getNormalizedValue());
    }
}
