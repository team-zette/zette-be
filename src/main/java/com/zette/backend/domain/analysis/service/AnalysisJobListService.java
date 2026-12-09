package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse.Counts;
import com.zette.backend.domain.analysis.dto.response.AnalysisJobListResponse.Item;
import com.zette.backend.domain.analysis.dto.response.AnalysisProcessingStage;
import com.zette.backend.domain.analysis.entity.AnalysisAttemptStatus;
import com.zette.backend.domain.analysis.entity.AnalysisJob;
import com.zette.backend.domain.analysis.repository.AnalysisAttemptRepository;
import com.zette.backend.domain.analysis.repository.AnalysisChecklistSummaryRepository;
import com.zette.backend.domain.analysis.repository.AnalysisChecklistSummaryRepository.TodoCounts;
import com.zette.backend.domain.analysis.repository.AnalysisItemCounts;
import com.zette.backend.domain.analysis.repository.AnalysisItemRepository;
import com.zette.backend.domain.analysis.repository.AnalysisJobRepository;
import com.zette.backend.domain.analysis.repository.AnalysisScheduleSummaryRepository;
import com.zette.backend.global.exception.BusinessException;
import com.zette.backend.global.exception.CommonErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 문서 목록. 상태 구분과 마감에 따른 정렬은 항목·일정을 계산해야 알 수 있어서, 사용자의 작업을 모두 읽어
 * 계산·정렬한 뒤 페이지를 나눈다. 사용자 한 명의 문서 수가 많지 않다는 전제다.
 */
@Service
public class AnalysisJobListService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_KEYWORD_LENGTH = 100;

    /** 확정 전 문서를 먼저, 그 안에서는 마감이 가까운 순. 나머지는 최근 접수순. */
    private static final Comparator<Summary> NEWEST_FIRST =
            Comparator.comparing((Summary summary) -> summary.job().getCreatedAt()).reversed()
                    .thenComparing(summary -> summary.job().getId(), Comparator.reverseOrder());

    private final AnalysisJobRepository jobRepository;
    private final AnalysisAttemptRepository attemptRepository;
    private final AnalysisItemRepository itemRepository;
    private final AnalysisScheduleSummaryRepository scheduleRepository;
    private final AnalysisChecklistSummaryRepository checklistRepository;
    private final AnalysisDeadlineFinder deadlineFinder;

    public AnalysisJobListService(
            AnalysisJobRepository jobRepository,
            AnalysisAttemptRepository attemptRepository,
            AnalysisItemRepository itemRepository,
            AnalysisScheduleSummaryRepository scheduleRepository,
            AnalysisChecklistSummaryRepository checklistRepository,
            AnalysisDeadlineFinder deadlineFinder) {
        this.jobRepository = jobRepository;
        this.attemptRepository = attemptRepository;
        this.itemRepository = itemRepository;
        this.scheduleRepository = scheduleRepository;
        this.checklistRepository = checklistRepository;
        this.deadlineFinder = deadlineFinder;
    }

    /**
     * @param keyword 파일명이나 공고 제목에 포함된 글자 (대소문자 무시). 비어 있으면 검색하지 않는다.
     */
    @Transactional(readOnly = true)
    public AnalysisJobListResponse getJobs(
            Long userId, AnalysisJobListFilter filter, String keyword, int page, int size) {
        // 마지막 조건은 조회 시작 위치(page * size)가 int 범위를 넘는 요청을 막는다.
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        }
        String normalizedKeyword = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        if (normalizedKeyword.length() > MAX_KEYWORD_LENGTH) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST, "검색어는 100자 이하로 입력해 주세요.");
        }

        Instant now = Instant.now();
        List<Summary> searched = summarize(userId, now).stream()
                .filter(summary -> matches(summary.job(), normalizedKeyword))
                .toList();
        Map<AnalysisJobListFilter, Long> countsByFilter = searched.stream()
                .collect(Collectors.groupingBy(Summary::category, () -> new EnumMap<>(AnalysisJobListFilter.class),
                        Collectors.counting()));
        List<Summary> filtered = searched.stream()
                .filter(summary -> filter == AnalysisJobListFilter.ALL || summary.category() == filter)
                .sorted(listOrder(now))
                .toList();

        int from = Math.min(page * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        return new AnalysisJobListResponse(
                filtered.subList(from, to).stream().map(Summary::toItem).toList(),
                page,
                size,
                filtered.size(),
                new Counts(
                        searched.size(),
                        countsByFilter.getOrDefault(AnalysisJobListFilter.PROCESSING, 0L),
                        countsByFilter.getOrDefault(AnalysisJobListFilter.FAILED, 0L),
                        countsByFilter.getOrDefault(AnalysisJobListFilter.UNCONFIRMED, 0L),
                        countsByFilter.getOrDefault(AnalysisJobListFilter.CONFIRMED, 0L)));
    }

    private List<Summary> summarize(Long userId, Instant now) {
        Map<Long, AnalysisItemCounts> itemCounts = itemRepository.countByUserId(userId).stream()
                .collect(Collectors.toMap(AnalysisItemCounts::jobId, Function.identity()));
        Map<Long, Long> scheduleCounts = scheduleRepository.countByJob(userId);
        Map<Long, TodoCounts> todoCounts = checklistRepository.countTodosByJob(userId);
        Map<Long, AnalysisDeadline> deadlines = deadlineFinder.findNearestByJob(userId, now);
        Set<Long> analyzingJobIds = new HashSet<>(
                attemptRepository.findJobIdsByUserIdAndStatus(userId, AnalysisAttemptStatus.RUNNING));

        List<Summary> summaries = new ArrayList<>();
        for (AnalysisJob job : jobRepository.findAllByUserId(userId)) {
            summaries.add(new Summary(
                    job,
                    AnalysisProcessingStage.of(job, analyzingJobIds.contains(job.getId())),
                    itemCounts.getOrDefault(job.getId(), AnalysisItemCounts.empty(job.getId())),
                    todoCounts.getOrDefault(job.getId(), TodoCounts.NONE),
                    scheduleCounts.getOrDefault(job.getId(), 0L),
                    deadlines.get(job.getId())));
        }
        return summaries;
    }

    private static boolean matches(AnalysisJob job, String keyword) {
        return job.getFileName().toLowerCase(Locale.ROOT).contains(keyword)
                || (job.getTitle() != null && job.getTitle().toLowerCase(Locale.ROOT).contains(keyword));
    }

    private Comparator<Summary> listOrder(Instant now) {
        Comparator<Summary> unconfirmedFirst =
                Comparator.comparing(summary -> summary.category() != AnalysisJobListFilter.UNCONFIRMED);
        return unconfirmedFirst.thenComparing((first, second) ->
                first.category() == AnalysisJobListFilter.UNCONFIRMED
                        ? compareByDeadline(first, second, now)
                        : NEWEST_FIRST.compare(first, second));
    }

    /** 지나지 않은 마감(가까운 순) → 지난 마감(최근 순) → 마감 없음. 같으면 최근 접수순. */
    private int compareByDeadline(Summary first, Summary second, Instant now) {
        int byGroup = Integer.compare(deadlineGroup(first, now), deadlineGroup(second, now));
        if (byGroup != 0) {
            return byGroup;
        }
        if (first.deadline() != null) {
            int byInstant = first.deadline().instant().compareTo(second.deadline().instant());
            int byDeadline = first.deadline().isPassed(now) ? -byInstant : byInstant;
            if (byDeadline != 0) {
                return byDeadline;
            }
        }
        return NEWEST_FIRST.compare(first, second);
    }

    private int deadlineGroup(Summary summary, Instant now) {
        if (summary.deadline() == null) {
            return 2;
        }
        return summary.deadline().isPassed(now) ? 1 : 0;
    }

    private record Summary(
            AnalysisJob job, AnalysisProcessingStage processingStage, AnalysisItemCounts counts, TodoCounts todos,
            long scheduleCount, AnalysisDeadline deadline) {

        AnalysisJobListFilter category() {
            return switch (job.getStatus()) {
                case PROCESSING -> AnalysisJobListFilter.PROCESSING;
                case FAILED, TIMED_OUT -> AnalysisJobListFilter.FAILED;
                case SUCCEEDED -> counts.unconfirmedCount() > 0
                        ? AnalysisJobListFilter.UNCONFIRMED
                        : AnalysisJobListFilter.CONFIRMED;
            };
        }

        Item toItem() {
            return Item.of(
                    job.getId(), job.getFileName(), job.getTitle(), job.getStatus(), processingStage,
                    job.getCreatedAt(), job.getCompletedAt(),
                    job.getFailureCode(), counts.itemCount(), counts.confirmedCount(), counts.unconfirmedCount(),
                    counts.excludedCount(), todos.todoCount(), todos.doneCount(), scheduleCount,
                    deadline == null ? null : deadline.apiValue(),
                    deadline == null ? null : deadline.hasTime(),
                    deadline == null ? null : deadline.confirmed());
        }
    }
}
