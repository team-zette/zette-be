UPDATE schedules
SET start_at = CASE
        WHEN start_at IS NULL THEN NULL
        ELSE DATE_SUB(start_at, INTERVAL 9 HOUR)
    END,
    end_at = CASE
        WHEN end_at IS NULL THEN NULL
        ELSE DATE_SUB(end_at, INTERVAL 9 HOUR)
    END,
    deadline_at = CASE
        WHEN deadline_at IS NULL THEN NULL
        ELSE DATE_SUB(deadline_at, INTERVAL 9 HOUR)
    END
WHERE all_day = FALSE;
