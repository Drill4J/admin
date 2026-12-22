ALTER TABLE metrics.builds
    ADD COLUMN IF NOT EXISTS total_packages   INT NULL,
    ADD COLUMN IF NOT EXISTS deployment_count INT NULL;

-- The builds pipeline is incremental; reset it so existing builds are re-extracted and the new columns are backfilled.
DELETE FROM metrics.etl_metadata WHERE pipeline_name = 'builds';
