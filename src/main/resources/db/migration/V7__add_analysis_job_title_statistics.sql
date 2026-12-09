ALTER TABLE analysis_jobs
    ADD COLUMN title VARCHAR(255) NULL,
    ADD COLUMN page_count INT NULL,
    ADD COLUMN table_count INT NULL,
    ADD COLUMN paragraph_count INT NULL,
    ADD COLUMN ocr_page_count INT NULL;
