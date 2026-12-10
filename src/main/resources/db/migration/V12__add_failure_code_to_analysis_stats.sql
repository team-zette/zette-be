ALTER TABLE analysis_stats
    ADD COLUMN failure_code VARCHAR(100) NULL AFTER status;
