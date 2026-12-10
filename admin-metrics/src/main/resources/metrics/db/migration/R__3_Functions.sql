-----------------------------------------------------------------
-- Repeatable migration script to create functions for metrics
-----------------------------------------------------------------

-----------------------------------------------------------------
-- Function to get methods of a build
-- @param input_build_id: The ID of the build
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_class_name_pattern: Optional pattern to filter methods by class name
-- @param input_method_name_pattern: Optional pattern to filter methods by method name
-- @returns TABLE: A table containing methods of the specified build
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_methods CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_methods(
    input_build_id VARCHAR,
    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_class_name_pattern VARCHAR DEFAULT NULL,
    input_method_name_pattern VARCHAR DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

	RETURN QUERY
    SELECT
        m.group_id::VARCHAR,
        m.app_id::VARCHAR,
        bm.build_id::VARCHAR,
        m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR AS return_type
    FROM metrics.build_methods bm
    JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
    WHERE bm.group_id = _group_id
        AND bm.app_id = _app_id
        AND bm.build_id = input_build_id
        -- Filters by methods
        AND (input_package_name_pattern IS NULL OR m.class_name LIKE input_package_name_pattern)
        AND (input_class_name_pattern IS NULL OR m.class_name LIKE input_class_name_pattern)
        AND (input_method_name_pattern IS NULL OR m.method_name LIKE input_method_name_pattern)
	;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get methods with coverage for a build
-- @param input_build_id: The ID of the build
-- @param input_build_ids: Array of build IDs
-- @param input_baseline_build_id: Optional baseline build ID for comparison
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_class_name_pattern: Optional pattern to filter methods by class name
-- @param input_method_name_pattern: Optional pattern to filter methods by method name
-- @param input_coverage_app_env_ids: Array of app environment IDs to filter coverage
-- @param input_coverage_branches: Array of branches to filter coverage
-- @param input_coverage_test_tags: Array of test tags to filter coverage
-- @param input_coverage_test_task_ids: Array of test task IDs to filter coverage
-- @param input_coverage_test_results: Array of test results to filter coverage
-- @param input_coverage_test_project_ids: Array of test project IDs to filter coverage
-- @param input_coverage_period_from: Optional timestamp to filter coverage by creation date
-- @param is_smart_coverage_before_build: Boolean value indicating whether smart coverage should only be considered up to the build date
-- @returns TABLE: A table containing methods with coverage information
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_methods_with_coverage CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_methods_with_coverage(
    input_build_id VARCHAR DEFAULT NULL,
	input_build_ids VARCHAR[] DEFAULT NULL,

    input_baseline_build_id VARCHAR DEFAULT NULL,
    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_class_name_pattern VARCHAR DEFAULT NULL,
    input_method_name_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_test_tags VARCHAR[] DEFAULT NULL,
    input_coverage_test_task_ids VARCHAR[] DEFAULT NULL,
    input_coverage_test_results VARCHAR[] DEFAULT NULL,
    input_coverage_test_project_ids VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL,

    include_smart_coverage BOOLEAN DEFAULT TRUE,
	is_smart_coverage_before_build BOOLEAN DEFAULT TRUE
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    method_id VARCHAR,
	signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    probes_count INT,
    isolated_covered_probes INT,
    isolated_missed_probes INT,
    isolated_probes_coverage_ratio FLOAT,
   	aggregated_covered_probes INT,
    aggregated_missed_probes INT,
    aggregated_probes_coverage_ratio FLOAT
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
	_build_ids VARCHAR[];
BEGIN
	IF input_build_id IS null AND input_build_ids IS null THEN
        RAISE EXCEPTION 'One of the following parameters must be set: input_build_id, input_build_ids';
    END IF;
	_build_ids = CASE WHEN input_build_ids IS null THEN array[input_build_id] ELSE input_build_ids END;
	_group_id = split_part(_build_ids[1], ':', 1);
	_app_id = split_part(_build_ids[1], ':', 2);

    RETURN QUERY
    WITH
	methods_with_coverage AS (
		SELECT
			bm.group_id,
			bm.app_id,
			bm.build_id,
			bm.method_id,
			BIT_COUNT(BIT_OR(ic.probes)) AS isolated_covered_probes,
			BIT_COUNT(BIT_OR(COALESCE(sc.probes, REPEAT('0', m.probes_count)::VARBIT) | COALESCE(ic.probes, REPEAT('0', m.probes_count)::VARBIT))) AS covered_probes
		FROM metrics.build_methods bm
		JOIN metrics.builds b ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
		JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
		LEFT JOIN metrics.build_methods baseline_bm ON baseline_bm.group_id = bm.group_id AND baseline_bm.app_id = bm.app_id
			AND baseline_bm.build_id = input_baseline_build_id
			AND baseline_bm.method_id = bm.method_id
		LEFT JOIN metrics.build_method_coverage ic ON ic.group_id = bm.group_id AND ic.app_id = bm.app_id AND ic.build_id = bm.build_id AND ic.method_id = bm.method_id
			-- Filters by isolated coverage
		  	AND (input_coverage_app_env_ids IS NULL OR ic.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
		  	AND (input_coverage_test_task_ids IS NULL OR ic.test_task_id = ANY(input_coverage_test_task_ids::VARCHAR[]))
		  	AND (input_coverage_test_results IS NULL OR ic.test_result = ANY(input_coverage_test_results::VARCHAR[]))
		  	AND (input_coverage_test_project_ids IS NULL OR ic.test_project_id = ANY(input_coverage_test_project_ids::VARCHAR[]))
		  	AND (input_coverage_period_from IS NULL OR ic.created_at_day >= input_coverage_period_from)
		LEFT JOIN metrics.method_daily_coverage sc ON include_smart_coverage IS true AND sc.group_id = bm.group_id AND sc.app_id = bm.app_id AND sc.method_id = bm.method_id
			-- Filters by smart coverage
			AND (is_smart_coverage_before_build IS false OR sc.created_at_day <= b.created_at_day)
			AND (input_coverage_branches IS NULL OR sc.branch = ANY(input_coverage_branches::VARCHAR[]))
		  	AND (input_coverage_app_env_ids IS NULL OR sc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
		  	AND (input_coverage_test_task_ids IS NULL OR sc.test_task_id = ANY(input_coverage_test_task_ids::VARCHAR[]))
		  	AND (input_coverage_test_results IS NULL OR sc.test_result = ANY(input_coverage_test_results::VARCHAR[]))
		  	AND (input_coverage_test_project_ids IS NULL OR sc.test_project_id = ANY(input_coverage_test_project_ids::VARCHAR[]))
		  	AND (input_coverage_period_from IS NULL OR sc.created_at_day >= input_coverage_period_from)
		WHERE bm.group_id = _group_id
			AND bm.app_id = _app_id
			AND bm.build_id = ANY(_build_ids)
			-- Filters by methods
			AND (input_baseline_build_id IS NULL OR baseline_bm.method_id IS NULL)
			AND (input_package_name_pattern IS NULL OR m.class_name LIKE input_package_name_pattern)
			AND (input_class_name_pattern IS NULL OR m.class_name LIKE input_class_name_pattern)
			AND (input_method_name_pattern IS NULL OR m.method_name LIKE input_method_name_pattern)
		GROUP BY bm.group_id, bm.app_id, bm.method_id, bm.build_id
	)
    SELECT
        mc.group_id::VARCHAR,
        mc.app_id::VARCHAR,
        mc.build_id::VARCHAR,
        mc.method_id::VARCHAR,
    	m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        m.probes_count::INT,

		COALESCE(mc.isolated_covered_probes, 0)::INT AS isolated_covered_probes,
        (m.probes_count - COALESCE(mc.isolated_covered_probes, 0))::INT AS isolated_missed_probes,
        COALESCE(CAST(COALESCE(mc.isolated_covered_probes, 0) AS FLOAT) / m.probes_count, 0.0) AS isolated_probes_coverage_ratio,

		COALESCE(mc.covered_probes, 0)::INT AS aggregated_covered_probes,
        (m.probes_count - COALESCE(mc.covered_probes, 0))::INT AS aggregated_missed_probes,
        COALESCE(CAST(COALESCE(mc.covered_probes, 0) AS FLOAT) / m.probes_count, 0.0) AS aggregated_probes_coverage_ratio
	FROM methods_with_coverage mc
	JOIN metrics.methods m ON m.group_id = mc.group_id AND m.app_id = mc.app_id AND m.method_id = mc.method_id
	;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get builds with coverage information
-- @param input_build_id: The ID of the build
-- @param input_build_ids: Array of build IDs
-- @param input_test_session_id: Optional test session ID to filter coverage
-- @param input_test_launch_id: Optional test launch ID to filter coverage
-- @param input_baseline_build_id: Optional baseline build ID for comparison
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_class_name_pattern: Optional pattern to filter methods by class name
-- @param input_method_name_pattern: Optional pattern to filter methods by method name
-- @param input_coverage_app_env_ids: Array of app environment IDs to filter coverage
-- @param input_coverage_branches: Array of branches to filter coverage
-- @param input_coverage_test_tags: Array of test tags to filter coverage
-- @param input_coverage_test_task_ids: Array of test task IDs to filter coverage
-- @param input_coverage_test_results: Array of test results to filter coverage
-- @param input_coverage_test_project_ids: Array of test project IDs to filter coverage
-- @param input_coverage_period_from: Optional timestamp to filter coverage by creation date
-- @param is_smart_coverage_before_build: Boolean value indicating whether smart coverage should only be considered up to the build date
-- @returns TABLE: A table containing builds with coverage information
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_builds_with_coverage CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_builds_with_coverage(
    input_build_id VARCHAR DEFAULT NULL,
    input_build_ids VARCHAR[] DEFAULT NULL,

    input_baseline_build_id VARCHAR DEFAULT NULL,
    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_class_name_pattern VARCHAR DEFAULT NULL,
    input_method_name_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_test_tags VARCHAR[] DEFAULT NULL,
    input_coverage_test_task_ids VARCHAR[] DEFAULT NULL,
    input_coverage_test_results VARCHAR[] DEFAULT NULL,
    input_coverage_test_project_ids VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL,

    include_smart_coverage BOOLEAN DEFAULT TRUE,
	is_smart_coverage_before_build BOOLEAN DEFAULT TRUE
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,

	total_probes INT,
    isolated_covered_probes INT,
    isolated_missed_probes INT,
    isolated_probes_coverage_ratio FLOAT,
	aggregated_covered_probes INT,
    aggregated_missed_probes INT,
    aggregated_probes_coverage_ratio FLOAT,

	total_methods INT,
    isolated_tested_methods INT,
	isolated_missed_methods INT,
    isolated_methods_coverage_ratio FLOAT,
    aggregated_tested_methods INT,
	aggregated_missed_methods INT,
    aggregated_methods_coverage_ratio FLOAT
) AS $$
DECLARE
    _build_ids VARCHAR[];
BEGIN
	IF input_build_id IS null AND input_build_ids IS null THEN
        RAISE EXCEPTION 'One of the following parameters must be set: input_build_id, input_build_ids';
    END IF;
	_build_ids = CASE WHEN input_build_ids IS null THEN array[input_build_id] ELSE input_build_ids END;

    RETURN QUERY
	WITH
    build_coverage AS (
        SELECT
            c.group_id,
            c.app_id,
            c.build_id,

            COALESCE(SUM(c.probes_count), 0) AS total_probes,
            COALESCE(SUM(c.isolated_covered_probes), 0) AS isolated_covered_probes,
            COALESCE(SUM(c.aggregated_covered_probes), 0) AS aggregated_covered_probes,

            COUNT(*) AS total_methods,
            COUNT(CASE WHEN c.isolated_covered_probes > 0 THEN c.method_id END) AS isolated_tested_methods,
            COUNT(CASE WHEN c.aggregated_covered_probes > 0 THEN c.method_id END) AS aggregated_tested_methods
        FROM metrics.get_methods_with_coverage(
            input_build_ids => _build_ids,

            input_baseline_build_id => input_baseline_build_id,
            input_package_name_pattern => input_package_name_pattern,
            input_class_name_pattern => input_class_name_pattern,
            input_method_name_pattern => input_method_name_pattern,

            input_coverage_app_env_ids => input_coverage_app_env_ids,
            input_coverage_branches => input_coverage_branches,
            input_coverage_test_tags => input_coverage_test_tags,
            input_coverage_test_task_ids => input_coverage_test_task_ids,
            input_coverage_test_results => input_coverage_test_results,
            input_coverage_test_project_ids => input_coverage_test_project_ids,
            input_coverage_period_from => input_coverage_period_from,

            include_smart_coverage => include_smart_coverage,
            is_smart_coverage_before_build => is_smart_coverage_before_build
        ) c
        GROUP BY c.group_id, c.app_id, c.build_id
    )
	SELECT
		c.group_id::VARCHAR,
		c.app_id::VARCHAR,
		c.build_id::VARCHAR,

		c.total_probes::INT,
		c.isolated_covered_probes::INT,
		(c.total_probes - c.isolated_covered_probes)::INT AS isolated_missed_probes,
		COALESCE(c.isolated_covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS isolated_probes_coverage_ratio,
		c.aggregated_covered_probes::INT,
		(c.total_probes - c.aggregated_covered_probes)::INT AS aggregated_missed_probes,
		COALESCE(c.aggregated_covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS aggregated_probes_coverage_ratio,

		c.total_methods::INT,
		c.isolated_tested_methods::INT,
		(c.total_methods - c.isolated_tested_methods)::INT AS isolated_missed_methods,
		COALESCE(c.isolated_tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS isolated_methods_coverage_ratio,
		c.aggregated_tested_methods::INT,
		(c.total_methods - c.aggregated_tested_methods)::INT AS aggregated_missed_methods,
		COALESCE(c.aggregated_tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS aggregated_methods_coverage_ratio
	FROM build_coverage c
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Deprecated, use get_builds_with_coverage_v3 instead
-----------------------------------------------------------------
-- DROP FUNCTION IF EXISTS metrics.get_builds_with_coverage_v2 CASCADE;

-----------------------------------------------------------------
-- Function to get changes in methods between two builds
-- @param input_build_id: The ID of the target build to compare
-- @param input_baseline_build_id: The ID of the baseline build for comparison
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_class_name_pattern: Optional pattern to filter methods by class name
-- @param input_method_name_pattern: Optional pattern to filter methods by method name
-- @param include_equal: Boolean value indicating whether to include methods that are equal in both builds
-- @param include_deleted: Boolean value indicating whether to include methods that were deleted in the target build
-- @returns TABLE: A table containing changes in methods between the two builds
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_changes CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_changes(
    input_build_id VARCHAR,
	input_baseline_build_id VARCHAR,

	input_package_name_pattern VARCHAR DEFAULT NULL,
	input_method_signature_pattern VARCHAR DEFAULT NULL,
	input_exclude_method_signatures VARCHAR[] DEFAULT NULL,
    input_class_name_pattern VARCHAR DEFAULT NULL,-- Deprecated, use input_method_signature_pattern
    input_method_name_pattern VARCHAR DEFAULT NULL, -- Deprecated, use input_method_signature_pattern

    include_equal BOOLEAN DEFAULT FALSE,
    include_deleted BOOLEAN DEFAULT FALSE
) RETURNS TABLE(
    group_id VARCHAR,
    app_id VARCHAR,
    signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    change_type VARCHAR
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

	RETURN QUERY
	WITH changes AS (
	    SELECT
            m.group_id,
            m.app_id,
            m.signature,
            MIN(m.class_name) AS class_name,
            MIN(m.method_name) AS method_name,
            MIN(m.method_params) AS method_params,
            MIN(m.return_type) AS return_type,
            MIN(bm.build_id) AS build_id,
            CASE
				WHEN COUNT(DISTINCT bm.method_id) > 1 THEN 'modified'
                WHEN COUNT(*) > 1 THEN 'equal'
                WHEN MIN(bm.build_id) = input_build_id THEN 'new'
                WHEN MIN(bm.build_id) = input_baseline_build_id THEN 'deleted'
                ELSE null
            END::VARCHAR AS change_type
        FROM metrics.build_methods bm
        JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
        WHERE bm.group_id = _group_id
            AND bm.app_id = _app_id
            AND bm.build_id IN (input_baseline_build_id, input_build_id)
            -- Filters by methods
            AND (input_package_name_pattern IS NULL OR m.class_name LIKE input_package_name_pattern)
            AND (input_method_signature_pattern IS NULL OR m.signature LIKE input_method_signature_pattern)
            AND (input_exclude_method_signatures IS NULL OR m.signature <> ALL(input_exclude_method_signatures::VARCHAR[]))
            -- Deprecated filters
            AND (input_class_name_pattern IS NULL OR m.class_name LIKE input_class_name_pattern)
            AND (input_method_name_pattern IS NULL OR m.method_name LIKE input_method_name_pattern)
        GROUP BY m.group_id, m.app_id, m.signature
	)
	SELECT
        m.group_id::VARCHAR,
        m.app_id::VARCHAR,
        m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        m.change_type::VARCHAR
    FROM changes m
    WHERE true
        -- Filters by changes
        AND (include_equal OR m.change_type <> 'equal')
        AND (include_deleted OR m.change_type <> 'deleted')
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get changes in methods with coverage between two builds
-- @param input_build_id: The ID of the target build to compare
-- @param input_baseline_build_id: The ID of the baseline build for comparison
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_class_name_pattern: Optional pattern to filter methods by class name
-- @param input_method_name_pattern: Optional pattern to filter methods by method name
-- @param input_coverage_app_env_ids: Array of app environment IDs to filter coverage
-- @param input_coverage_branches: Array of branches to filter coverage
-- @param input_coverage_test_tags: Array of test tags to filter coverage
-- @param input_coverage_test_task_ids: Array of test task IDs to filter coverage
-- @param input_coverage_test_results: Array of test results to filter coverage
-- @param input_coverage_test_project_ids: Array of test project IDs to filter coverage
-- @param input_coverage_period_from: Optional timestamp to filter coverage by creation date
-- @param is_smart_coverage_before_build: Boolean value indicating whether smart coverage should only be considered up to the build date
-- @returns TABLE: A table containing changes in methods with coverage information between the two builds
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_changes_with_coverage CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_changes_with_coverage(
    input_build_id VARCHAR,
	input_baseline_build_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_class_name_pattern VARCHAR DEFAULT NULL,
    input_method_name_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_test_tags VARCHAR[] DEFAULT NULL,
    input_coverage_test_task_ids VARCHAR[] DEFAULT NULL,
    input_coverage_test_results VARCHAR[] DEFAULT NULL,
    input_coverage_test_project_ids VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL,

    include_smart_coverage BOOLEAN DEFAULT TRUE,
    is_smart_coverage_before_build BOOLEAN DEFAULT TRUE,

    include_deleted BOOLEAN DEFAULT false,
    include_equal BOOLEAN DEFAULT false
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    probes_count INT,
    isolated_covered_probes INT,
    isolated_missed_probes INT,
    isolated_probes_coverage_ratio FLOAT,
   	aggregated_covered_probes INT,
    aggregated_missed_probes INT,
    aggregated_probes_coverage_ratio FLOAT,
    change_type VARCHAR
) AS $$
BEGIN
    RETURN QUERY
    SELECT
        m.group_id::VARCHAR,
        m.app_id::VARCHAR,
        m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        c.probes_count::INT,

        c.isolated_covered_probes::INT,
        c.isolated_missed_probes::INT,
        c.isolated_probes_coverage_ratio::FLOAT,

        c.aggregated_covered_probes::INT,
        c.aggregated_missed_probes::INT,
        c.aggregated_probes_coverage_ratio::FLOAT,

        m.change_type::VARCHAR
    FROM metrics.get_changes(
    	input_build_id => input_build_id,
    	input_baseline_build_id => input_baseline_build_id,
    	input_package_name_pattern => input_package_name_pattern,
    	input_class_name_pattern => input_class_name_pattern,
    	input_method_name_pattern => input_method_name_pattern,
    	include_deleted => include_deleted,
    	include_equal => include_equal
    ) m
    LEFT JOIN metrics.get_methods_with_coverage(
    	input_build_id => input_build_id,
        input_baseline_build_id => input_baseline_build_id,
        input_package_name_pattern => input_package_name_pattern,
        input_class_name_pattern => input_class_name_pattern,
        input_method_name_pattern => input_method_name_pattern,

        input_coverage_app_env_ids => input_coverage_app_env_ids,
        input_coverage_branches => input_coverage_branches,
        input_coverage_test_tags => input_coverage_test_tags,
        input_coverage_test_task_ids => input_coverage_test_task_ids,
        input_coverage_test_results => input_coverage_test_results,
        input_coverage_test_project_ids => input_coverage_test_project_ids,
        input_coverage_period_from => input_coverage_period_from,

        include_smart_coverage => include_smart_coverage,
        is_smart_coverage_before_build => is_smart_coverage_before_build
    ) c ON c.signature = m.signature
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Deprecated, use get_impacted_tests_v2 instead
-----------------------------------------------------------------
--DROP FUNCTION IF EXISTS metrics.get_impacted_tests CASCADE;

-----------------------------------------------------------------
-- Function to get similar builds based on method changes
-- @param input_build_id: The ID of the target build to analyze
-- @param input_branches: Optional array of branches to filter builds
-- @returns TABLE: A table containing similar builds based on method changes
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_similar_builds CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_similar_builds(
    input_build_id VARCHAR DEFAULT NULL,
    input_branches VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
	target_total_methods BIGINT,
	target_equal_methods BIGINT,
	identity_ratio FLOAT
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

	RETURN QUERY
	WITH
	    target_build AS (
            SELECT
                COUNT(*) AS target_total_methods
            FROM metrics.build_methods bm
            JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
            WHERE bm.group_id = _group_id
                AND bm.app_id = _app_id
                AND bm.build_id = input_build_id
            GROUP BY bm.group_id, bm.app_id, bm.build_id
        ),
	    builds AS (
	        SELECT
                bm.group_id::VARCHAR,
                bm.app_id::VARCHAR,
                bm.build_id::VARCHAR,
                COUNT(*) AS target_equal_methods
            FROM metrics.build_methods bm
            JOIN metrics.builds b ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
            JOIN metrics.build_methods tm ON tm.group_id = bm.group_id AND tm.app_id = bm.app_id AND tm.method_id = bm.method_id
            JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
            WHERE bm.group_id = _group_id
                AND bm.app_id = _app_id
                AND tm.build_id = input_build_id
                AND bm.build_id <> input_build_id
                -- Filters by builds
                AND (input_branches IS NULL OR b.branch = ANY(input_branches::VARCHAR[]))
            GROUP BY bm.group_id, bm.app_id, bm.build_id
	    )
	SELECT
        b.group_id,
        b.app_id,
        b.build_id,
        tb.target_total_methods,
        b.target_equal_methods,
        COALESCE(CAST(b.target_equal_methods AS FLOAT) / NULLIF(tb.target_total_methods, 0), 0.0) AS identity_ratio
    FROM builds b, target_build tb
	;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Deprecated, use get_recommended_tests_v2 instead
-----------------------------------------------------------------
--DROP FUNCTION IF EXISTS metrics.get_recommended_tests CASCADE;

-----------------------------------------------------------------
-- Deprecated, use get_impacted_methods_v2 instead
-----------------------------------------------------------------
--DROP FUNCTION IF EXISTS metrics.get_impacted_methods CASCADE;

-----------------------------------------------------------------
-- Deprecated, use get_impacted_tests_v3 instead
-----------------------------------------------------------------
--DROP FUNCTION IF EXISTS metrics.get_recommended_tests_v2 CASCADE;

-----------------------------------------------------------------
-- Function to get tests with impact status based on test impact analysis
-- @param input_build_id: The ID of the target build to analyze
-- @param input_baseline_build_id: The ID of the baseline build for comparison

-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_method_signature_pattern: Optional pattern to select which tests to return (counts stay over full change set)
-- @param input_exclude_method_signatures: Optional array of method signatures to exclude from analysis

-- @param input_test_task_id: Optional test task ID to filter tests
-- @param input_test_tags: Array of test tags to filter tests
-- @param input_test_path_pattern: Optional pattern to filter tests by path
-- @param input_test_name_pattern: Optional pattern to filter tests by name
-- @param input_test_project_id: Optional test project ID to filter tests

-- @param input_coverage_branches: Array of branch names to filter coverage
-- @param input_coverage_app_env_ids: Array of app environment IDs to filter coverage

-- @param input_impact_statuses: Array of impact statuses (IMPACTED, NOT_IMPACTED, UNKNOWN_IMPACT) to filter results
-- @returns TABLE: A table containing impacted tests and their methods based on test impact analysis
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_impacted_tests_v3 CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_impacted_tests_v3(
    input_build_id VARCHAR,
    input_baseline_build_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_method_signature_pattern VARCHAR DEFAULT NULL,
    input_exclude_method_signatures VARCHAR[] DEFAULT NULL,

    input_test_task_id VARCHAR DEFAULT NULL,
    input_test_tags VARCHAR[] DEFAULT NULL,
    input_test_path_pattern VARCHAR DEFAULT NULL,
    input_test_name_pattern VARCHAR DEFAULT NULL,
    input_test_project_id VARCHAR DEFAULT NULL,

    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,

    input_impact_statuses VARCHAR[] DEFAULT ARRAY['IMPACTED']::VARCHAR[]
) RETURNS TABLE(
                   group_id VARCHAR,
                   test_project_id VARCHAR,
                   test_definition_id VARCHAR,
                   test_path VARCHAR,
                   test_name VARCHAR,
                   test_tags VARCHAR[],
                   test_metadata JSON,
                   test_runner VARCHAR,
                   test_task_ids VARCHAR[],
                   impact_status VARCHAR,
                   impacted_methods NUMERIC
               ) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
    _group_id = split_part(input_build_id, ':', 1);
    _app_id = split_part(input_build_id, ':', 2);

    IF (input_impact_statuses = ARRAY['IMPACTED']::VARCHAR[]) THEN RETURN QUERY
        WITH
            -- Full change set for impacted-methods counts (signature filter applied separately for test selection)
            changes AS (
                SELECT
                    m.group_id,
                    m.app_id,
                    m.signature,
                    m.class_name,
                    m.method_name,
                    m.method_params,
                    m.return_type,
                    m.change_type
                FROM metrics.get_changes(
                             input_build_id => input_build_id,
                             input_baseline_build_id => input_baseline_build_id,
                             input_package_name_pattern => input_package_name_pattern,
                             input_exclude_method_signatures => input_exclude_method_signatures,
                             include_deleted => true,
                             include_equal => false
                     ) m
            ),
            -- methodSignaturePattern only selects which tests to return (matches_signature_pattern); counts stay over full change set
            impacted_tests AS (
                SELECT
                    tc.test_project_id,
                    tc.test_definition_id,
                    ARRAY_AGG(DISTINCT tc.test_task_id) FILTER (WHERE tc.test_task_id != '') AS test_task_ids,
                    COUNT(DISTINCT tc.signature) AS impacted_methods,
                    BOOL_OR(changed_m.signature LIKE input_method_signature_pattern) AS matches_signature_pattern
                FROM metrics.test_to_code_mapping tc
                         JOIN changes changed_m ON changed_m.group_id = tc.group_id AND changed_m.app_id = tc.app_id AND changed_m.signature = tc.signature
                         JOIN metrics.test_definitions td ON td.group_id = tc.group_id AND td.test_definition_id = tc.test_definition_id
                WHERE tc.group_id = _group_id
                  AND tc.app_id = _app_id
                  -- Filters by coverage
                  AND (input_coverage_branches IS NULL OR tc.branch = ANY(input_coverage_branches::VARCHAR[]))
                  AND (input_coverage_app_env_ids IS NULL OR tc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
                  -- Filters by tests
                  AND (input_test_task_id IS NULL OR tc.test_task_id = input_test_task_id)
                  AND (input_test_tags IS NULL OR td.test_tags && input_test_tags::VARCHAR[])
                  AND (input_test_path_pattern IS NULL OR td.test_path LIKE input_test_path_pattern)
                  AND (input_test_name_pattern IS NULL OR td.test_name LIKE input_test_name_pattern)
                  AND (input_test_project_id IS NULL OR td.test_project_id = input_test_project_id)
                GROUP BY tc.test_project_id, tc.test_definition_id
            )
        SELECT
            td.group_id,
            td.test_project_id::VARCHAR,
            td.test_definition_id,
            td.test_path,
            td.test_name,
            td.test_tags,
            td.test_metadata::JSON,
            td.test_runner,
            it.test_task_ids::VARCHAR[],
            'IMPACTED'::VARCHAR AS impact_status,
            it.impacted_methods::NUMERIC
        FROM metrics.test_definitions td
        JOIN impacted_tests it ON it.test_definition_id = td.test_definition_id AND it.test_project_id = td.test_project_id
        WHERE td.group_id = _group_id
          AND (
            input_method_signature_pattern IS NULL
                OR it.matches_signature_pattern
            )
    ;
    ELSE RETURN QUERY
        WITH
            -- Full change set for impacted-methods counts (signature filter applied separately for test selection)
            changes AS (
                SELECT
                    m.group_id,
                    m.app_id,
                    m.signature,
                    m.class_name,
                    m.method_name,
                    m.method_params,
                    m.return_type,
                    m.change_type
                FROM metrics.get_changes(
                             input_build_id => input_build_id,
                             input_baseline_build_id => input_baseline_build_id,
                             input_package_name_pattern => input_package_name_pattern,
                             input_exclude_method_signatures => input_exclude_method_signatures,
                             include_deleted => true,
                             include_equal => false
                     ) m
            ),
            -- methodSignaturePattern only selects which tests to return (matches_signature_pattern); counts stay over full change set
            impacted_tests AS (
                SELECT
                    td.test_project_id,
                    td.test_definition_id,
                    ARRAY_AGG(DISTINCT tc.test_task_id) FILTER (WHERE tc.test_task_id != '') AS test_task_ids,
                    BOOL_AND(CASE WHEN tc.test_definition_id IS NULL THEN TRUE ELSE FALSE END) AS unknown_impact,
                    BOOL_OR(CASE WHEN changed_m.signature IS NOT NULL THEN TRUE ELSE FALSE END) AS impacted,
                    COUNT(DISTINCT changed_m.signature) AS impacted_methods,
                    BOOL_OR(changed_m.signature LIKE input_method_signature_pattern) AS matches_signature_pattern
                FROM metrics.test_definitions td
                LEFT JOIN metrics.test_to_code_mapping tc ON td.group_id = tc.group_id
                    AND td.test_definition_id = tc.test_definition_id
                    AND tc.app_id = _app_id
                    AND td.test_project_id = tc.test_project_id
                    -- Filters by coverage
                    AND (input_coverage_branches IS NULL OR tc.branch = ANY(input_coverage_branches::VARCHAR[]))
                    AND (input_coverage_app_env_ids IS NULL OR tc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
                    AND (input_test_task_id IS NULL OR tc.test_task_id = input_test_task_id)
                         LEFT JOIN changes changed_m ON changed_m.group_id = tc.group_id AND changed_m.app_id = tc.app_id AND changed_m.signature = tc.signature
                WHERE td.group_id = _group_id
                  -- Filters by tests
                  AND (input_test_tags IS NULL OR td.test_tags && input_test_tags::VARCHAR[])
                  AND (input_test_path_pattern IS NULL OR td.test_path LIKE input_test_path_pattern)
                  AND (input_test_name_pattern IS NULL OR td.test_name LIKE input_test_name_pattern)
                  AND (input_test_project_id IS NULL OR td.test_project_id = input_test_project_id)
                GROUP BY td.test_project_id, td.test_definition_id
            )
        SELECT
            td.group_id,
            td.test_project_id::VARCHAR,
            td.test_definition_id,
            td.test_path,
            td.test_name,
            td.test_tags,
            td.test_metadata::JSON,
            td.test_runner,
            it.test_task_ids::VARCHAR[],
            (CASE
                 WHEN it.impacted IS TRUE THEN 'IMPACTED'
                 WHEN it.unknown_impact IS FALSE THEN 'NOT_IMPACTED'
                 ELSE 'UNKNOWN_IMPACT'
                END)::VARCHAR AS impact_status,
            it.impacted_methods::NUMERIC
        FROM metrics.test_definitions td
                 JOIN impacted_tests it ON it.test_definition_id = td.test_definition_id AND it.test_project_id = td.test_project_id
        WHERE td.group_id = _group_id
          -- Filters by test impact statuses
          AND (input_impact_statuses IS NULL
            OR (it.impacted IS TRUE AND 'IMPACTED' = ANY(input_impact_statuses))
            OR (it.impacted IS FALSE AND it.unknown_impact IS FALSE AND 'NOT_IMPACTED' = ANY(input_impact_statuses))
            OR (it.unknown_impact IS TRUE AND 'UNKNOWN_IMPACT' = ANY(input_impact_statuses))
            )
          AND (
            input_method_signature_pattern IS NULL
                OR it.matches_signature_pattern
            )
    ;
    END IF;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get methods that caused affected tests based on test impact analysis (v2)
-- @param input_build_id: The ID of the target build to analyze
-- @param input_baseline_build_id: The ID of the baseline build for comparison
-- @param input_package_name_pattern: Optional pattern to filter methods by package name
-- @param input_method_signature_pattern: Optional pattern to filter methods by signature
-- @param input_test_task_id: Optional test task ID to filter tests
-- @param input_test_tags: Array of test tags to filter tests
-- @param input_test_path_pattern: Optional pattern to filter tests by path
-- @param input_test_name_pattern: Optional pattern to filter tests by name
-- @param input_test_project_id: Optional test project ID to filter tests
-- @param input_coverage_app_env_ids: Array of app environment IDs to filter coverage
-- @param input_coverage_period_from: Optional timestamp to filter coverage by creation date
-- @param input_coverage_period_until: Optional timestamp to filter coverage by creation date
-- @returns TABLE: A table containing impacted tests and their methods based on changes in the specified builds
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_impacted_methods_v2 CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_impacted_methods_v2(
    input_build_id VARCHAR,
	input_baseline_build_id VARCHAR,

	input_package_name_pattern VARCHAR DEFAULT NULL,
	input_method_signature_pattern VARCHAR DEFAULT NULL,
	input_exclude_method_signatures VARCHAR[] DEFAULT NULL,

    input_test_task_id VARCHAR DEFAULT NULL,
    input_test_tags VARCHAR[] DEFAULT NULL,
    input_test_path_pattern VARCHAR DEFAULT NULL,
    input_test_name_pattern VARCHAR DEFAULT NULL,
    input_test_project_id VARCHAR DEFAULT NULL,

    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL
) RETURNS TABLE(
    group_id VARCHAR,
    app_id VARCHAR,
    signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
	impacted_tests NUMERIC
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

	RETURN QUERY
    WITH
	changes AS (
	    SELECT
	        m.group_id,
            m.app_id,
            m.signature,
            m.class_name,
            m.method_name,
            m.method_params,
            m.return_type,
            m.change_type
        FROM metrics.get_changes(
            input_build_id => input_build_id,
            input_baseline_build_id => input_baseline_build_id,
            input_package_name_pattern => input_package_name_pattern,
            input_method_signature_pattern => input_method_signature_pattern,
            input_exclude_method_signatures => input_exclude_method_signatures,
            include_deleted => true,
            include_equal => false
        ) m
    )
    SELECT
		tc.group_id::VARCHAR,
		tc.app_id::VARCHAR,
		tc.signature::VARCHAR,
		MIN(changed_m.class_name)::VARCHAR AS class_name,
		MIN(changed_m.method_name)::VARCHAR AS method_name,
		MIN(changed_m.method_params)::VARCHAR AS method_params,
		MIN(changed_m.return_type)::VARCHAR AS return_type,
		COUNT(DISTINCT tc.test_definition_id)::NUMERIC AS impacted_tests
	FROM metrics.test_to_code_mapping tc
	JOIN changes changed_m ON changed_m.group_id = tc.group_id AND changed_m.app_id = tc.app_id AND changed_m.signature = tc.signature
	JOIN metrics.test_definitions td ON td.group_id = tc.group_id AND td.test_definition_id = tc.test_definition_id AND td.test_project_id = tc.test_project_id
	WHERE tc.group_id = _group_id
		AND tc.app_id = _app_id
		-- Filters by coverage
        AND (input_coverage_branches IS NULL OR tc.branch = ANY(input_coverage_branches::VARCHAR[]))
        AND (input_coverage_app_env_ids IS NULL OR tc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
		-- Filters by tests
		AND (input_test_task_id IS NULL OR tc.test_task_id = input_test_task_id)
		AND (input_test_tags IS NULL OR td.test_tags && input_test_tags::VARCHAR[])
		AND (input_test_path_pattern IS NULL OR td.test_path LIKE input_test_path_pattern)
		AND (input_test_name_pattern IS NULL OR td.test_name LIKE input_test_name_pattern)
		AND (input_test_project_id IS NULL OR td.test_project_id = input_test_project_id)
	GROUP BY tc.group_id, tc.app_id, tc.signature
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;


DROP FUNCTION IF EXISTS metrics.get_builds_with_coverage_by_test_session CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_builds_with_coverage_by_test_session(
    input_build_id VARCHAR,
    input_test_session_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_signature_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_test_tags VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    test_session_id VARCHAR,

	total_probes INT,
    covered_probes INT,
    missed_probes INT,
    probes_coverage_ratio FLOAT,


	total_methods INT,
    tested_methods INT,
	missed_methods INT,
    methods_coverage_ratio FLOAT
) AS $$
BEGIN
    RETURN QUERY
	WITH
    test_session_coverage AS (
        SELECT
            c.group_id,
            c.app_id,
            c.build_id,
            input_test_session_id::VARCHAR AS test_session_id,

            COALESCE(SUM(c.probes_count), 0) AS total_probes,
            COALESCE(SUM(c.covered_probes), 0) AS covered_probes,

            COUNT(*) AS total_methods,
            COUNT(CASE WHEN c.covered_probes > 0 THEN c.method_id END) AS tested_methods
        FROM metrics.get_methods_with_coverage_by_test_session(
            input_build_id => input_build_id,
            input_test_session_id => input_test_session_id,

            input_package_name_pattern => input_package_name_pattern,
            input_signature_pattern => input_signature_pattern,

            input_coverage_app_env_ids => input_coverage_app_env_ids,
            input_coverage_test_tags => input_coverage_test_tags
        ) c
        GROUP BY c.group_id, c.app_id, c.build_id
    )
	SELECT
		c.group_id::VARCHAR,
		c.app_id::VARCHAR,
		c.build_id::VARCHAR,
		c.test_session_id::VARCHAR,

		c.total_probes::INT,
		c.covered_probes::INT,
		(c.total_probes - c.covered_probes)::INT AS missed_probes,
		COALESCE(c.covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS probes_coverage_ratio,

		c.total_methods::INT,
		c.tested_methods::INT,
		(c.total_methods - c.tested_methods)::INT AS missed_methods,
		COALESCE(c.tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS methods_coverage_ratio
	FROM test_session_coverage c
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;


DROP FUNCTION IF EXISTS metrics.get_methods_with_coverage_by_test_session CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_methods_with_coverage_by_test_session(
    input_build_id VARCHAR,
    input_test_session_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_signature_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_test_tags VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    test_session_id VARCHAR,
    method_id VARCHAR,
	signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    probes_count INT,
    covered_probes INT,
    missed_probes INT,
    probes_coverage_ratio FLOAT
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

    RETURN QUERY
    WITH
	methods_with_coverage_by_test_session AS (
		SELECT
			bm.group_id,
			bm.app_id,
			bm.build_id,
			bm.method_id,
			ic.test_session_id,
			BIT_COUNT(BIT_OR(ic.probes)) AS covered_probes
		FROM metrics.build_methods bm
		JOIN metrics.builds b ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
		JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
		LEFT JOIN metrics.build_method_test_session_coverage ic ON ic.group_id = bm.group_id AND ic.app_id = bm.app_id AND ic.build_id = bm.build_id AND ic.method_id = bm.method_id AND ic.test_session_id = input_test_session_id
			-- Filters by isolated coverage
		  	AND (input_coverage_app_env_ids IS NULL OR ic.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
		  	AND (input_coverage_test_tags IS NULL OR ic.test_tag = ANY(input_coverage_test_tags::VARCHAR[]))
		WHERE bm.group_id = _group_id
			AND bm.app_id = _app_id
			AND bm.build_id = input_build_id
			-- Filters by methods
			AND (input_package_name_pattern IS NULL OR m.class_name LIKE input_package_name_pattern)
			AND (input_signature_pattern IS NULL OR m.signature LIKE input_signature_pattern)
		GROUP BY bm.group_id, bm.app_id, bm.build_id, ic.test_session_id, bm.method_id
	)
    SELECT
        c.group_id::VARCHAR,
        c.app_id::VARCHAR,
        c.build_id::VARCHAR,
        c.test_session_id::VARCHAR,
        c.method_id::VARCHAR,
    	m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        m.probes_count::INT,

		COALESCE(c.covered_probes, 0)::INT AS covered_probes,
        (m.probes_count - COALESCE(c.covered_probes, 0))::INT AS missed_probes,
        COALESCE(CAST(COALESCE(c.covered_probes, 0) AS FLOAT) / m.probes_count, 0.0) AS probes_coverage_ratio
	FROM methods_with_coverage_by_test_session c
	JOIN metrics.methods m ON m.group_id = c.group_id AND m.app_id = c.app_id AND m.method_id = c.method_id
	;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;


DROP FUNCTION IF EXISTS metrics.get_builds_with_coverage_by_test_definition CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_builds_with_coverage_by_test_definition(
    input_build_id VARCHAR,
    input_test_session_id VARCHAR,
    input_test_definition_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_signature_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    test_session_id VARCHAR,
    test_definition_id VARCHAR,

	total_probes INT,
    covered_probes INT,
    missed_probes INT,
    probes_coverage_ratio FLOAT,


	total_methods INT,
    tested_methods INT,
	missed_methods INT,
    methods_coverage_ratio FLOAT
) AS $$
BEGIN
    RETURN QUERY
	WITH
    test_definition_coverage AS (
        SELECT
            c.group_id,
            c.app_id,
            c.build_id,
            input_test_session_id::VARCHAR AS test_session_id,
            input_test_definition_id::VARCHAR AS test_definition_id,

            COALESCE(SUM(c.probes_count), 0) AS total_probes,
            COALESCE(SUM(c.covered_probes), 0) AS covered_probes,

            COUNT(*) AS total_methods,
            COUNT(CASE WHEN c.covered_probes > 0 THEN c.method_id END) AS tested_methods
        FROM metrics.get_methods_with_coverage_by_test_definition(
            input_build_id => input_build_id,
            input_test_session_id => input_test_session_id,
            input_test_definition_id => input_test_definition_id,

            input_package_name_pattern => input_package_name_pattern,
            input_signature_pattern => input_signature_pattern,

            input_coverage_app_env_ids => input_coverage_app_env_ids
        ) c
        GROUP BY c.group_id, c.app_id, c.build_id
    )
	SELECT
		c.group_id::VARCHAR,
		c.app_id::VARCHAR,
		c.build_id::VARCHAR,
		c.test_session_id::VARCHAR,
		c.test_definition_id::VARCHAR,

		c.total_probes::INT,
		c.covered_probes::INT,
		(c.total_probes - c.covered_probes)::INT AS missed_probes,
		COALESCE(c.covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS probes_coverage_ratio,

		c.total_methods::INT,
		c.tested_methods::INT,
		(c.total_methods - c.tested_methods)::INT AS missed_methods,
		COALESCE(c.tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS methods_coverage_ratio
	FROM test_definition_coverage c
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;


DROP FUNCTION IF EXISTS metrics.get_methods_with_coverage_by_test_definition CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_methods_with_coverage_by_test_definition(
    input_build_id VARCHAR,
    input_test_session_id VARCHAR,
    input_test_definition_id VARCHAR,

    input_package_name_pattern VARCHAR DEFAULT NULL,
    input_signature_pattern VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,
    test_session_id VARCHAR,
    test_definition_id VARCHAR,
    method_id VARCHAR,
	signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    probes_count INT,
    covered_probes INT,
    missed_probes INT,
    probes_coverage_ratio FLOAT
) AS $$
DECLARE
    _group_id VARCHAR;
    _app_id VARCHAR;
BEGIN
	_group_id = split_part(input_build_id, ':', 1);
	_app_id = split_part(input_build_id, ':', 2);

    RETURN QUERY
    WITH
	methods_with_coverage_by_test_definition AS (
		SELECT
			bm.group_id,
			bm.app_id,
			bm.build_id,
			bm.method_id,
			input_test_session_id AS test_session_id,
			input_test_definition_id AS test_definition_id,
			BIT_COUNT(BIT_OR(ic.probes)) AS covered_probes
		FROM metrics.build_methods bm
		JOIN metrics.builds b ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
		JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
		LEFT JOIN metrics.build_method_test_definition_coverage ic ON ic.group_id = bm.group_id AND ic.app_id = bm.app_id AND ic.build_id = bm.build_id AND ic.method_id = bm.method_id
		    AND ic.test_session_id = input_test_session_id AND ic.test_definition_id = input_test_definition_id
			-- Filters by isolated coverage
		  	AND (input_coverage_app_env_ids IS NULL OR ic.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
		WHERE bm.group_id = _group_id
			AND bm.app_id = _app_id
			AND bm.build_id = input_build_id
			-- Filters by methods
			AND (input_package_name_pattern IS NULL OR m.class_name LIKE input_package_name_pattern)
			AND (input_signature_pattern IS NULL OR m.signature LIKE input_signature_pattern)
		GROUP BY bm.group_id, bm.app_id, bm.build_id, bm.method_id
	)
    SELECT
        c.group_id::VARCHAR,
        c.app_id::VARCHAR,
        c.build_id::VARCHAR,
        c.test_session_id::VARCHAR,
        c.test_definition_id::VARCHAR,
        c.method_id::VARCHAR,
    	m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        m.probes_count::INT,

		COALESCE(c.covered_probes, 0)::INT AS covered_probes,
        (m.probes_count - COALESCE(c.covered_probes, 0))::INT AS missed_probes,
        COALESCE(CAST(COALESCE(c.covered_probes, 0) AS FLOAT) / m.probes_count, 0.0) AS probes_coverage_ratio
	FROM methods_with_coverage_by_test_definition c
	JOIN metrics.methods m ON m.group_id = c.group_id AND m.app_id = c.app_id AND m.method_id = c.method_id
	;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get builds with coverage v3 (multi-app variant of v2)
-- Extends v2 by supporting build_ids from multiple apps in a single call,
-- and an array of baseline build IDs (one per app) for change comparison.
-- @param input_build_ids: Array of build IDs (may span multiple group/app combinations)
-- @param input_baseline_build_ids: Optional array of baseline build IDs for change comparison
-- @param input_coverage_app_env_ids: Filter coverage by app environment IDs
-- @param input_coverage_branches: Filter smart coverage by branches
-- @param input_coverage_test_results: Filter coverage by test results
-- @param input_coverage_test_project_ids: Filter coverage by test project IDs
-- @param input_coverage_period_from: Filter coverage from this timestamp
-- @param include_smart_coverage: Whether to include aggregated (smart/historical) coverage
-- @param is_smart_coverage_before_build: Whether to restrict smart coverage to dates before build
-- @returns TABLE: A table containing one row per build with coverage information
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_builds_with_coverage_v3 CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_builds_with_coverage_v3(
    input_build_ids VARCHAR[] DEFAULT NULL,
    input_baseline_build_ids VARCHAR[] DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_test_results VARCHAR[] DEFAULT NULL,
    input_coverage_test_project_ids VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL,

    include_smart_coverage BOOLEAN DEFAULT TRUE,
    is_smart_coverage_before_build BOOLEAN DEFAULT TRUE
)
RETURNS TABLE (
    group_id VARCHAR,
    app_id VARCHAR,
    build_id VARCHAR,

    total_probes INT,
    isolated_covered_probes INT,
    isolated_missed_probes INT,
    isolated_probes_coverage_ratio FLOAT,
    aggregated_covered_probes INT,
    aggregated_missed_probes INT,
    aggregated_probes_coverage_ratio FLOAT,

    total_methods INT,
    isolated_tested_methods INT,
    isolated_missed_methods INT,
    isolated_methods_coverage_ratio FLOAT,
    aggregated_tested_methods INT,
    aggregated_missed_methods INT,
    aggregated_methods_coverage_ratio FLOAT,

    total_change_probes INT,
    isolated_covered_change_probes INT,
    isolated_missed_change_probes INT,
    isolated_change_probes_coverage_ratio FLOAT,
    aggregated_covered_change_probes INT,
    aggregated_missed_change_probes INT,
    aggregated_change_probes_coverage_ratio FLOAT,

    total_change_methods INT,
    isolated_tested_change_methods INT,
    isolated_missed_change_methods INT,
    isolated_change_methods_coverage_ratio FLOAT,
    aggregated_tested_change_methods INT,
    aggregated_missed_change_methods INT,
    aggregated_change_methods_coverage_ratio FLOAT
) AS $$
BEGIN
    IF input_build_ids IS NULL THEN
        RAISE EXCEPTION 'input_build_ids must be set';
    END IF;

    RETURN QUERY
        WITH
            build_method_changes AS (
                SELECT
                    b.group_id,
                    b.app_id,
                    b.build_id,
                    bm.method_id,
                    (CASE WHEN baseline_bm.method_id IS NULL AND m.ignore IS FALSE THEN m.probes_count ELSE 0 END) AS change_probes_count,
                    (CASE WHEN baseline_bm.method_id IS NULL AND m.ignore IS FALSE THEN 1 ELSE 0 END) AS change_methods_count,
                    REPEAT(CASE WHEN baseline_bm.method_id IS NULL THEN '1' ELSE '0' END, m.probes_count::INT)::VARBIT AS mask
                FROM metrics.builds b
                JOIN metrics.build_methods bm ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
                JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id
                LEFT JOIN metrics.build_methods baseline_bm ON baseline_bm.group_id = bm.group_id AND baseline_bm.app_id = bm.app_id
                    AND baseline_bm.build_id = ANY(input_baseline_build_ids)
                    AND baseline_bm.method_id = bm.method_id
                WHERE b.build_id = ANY(input_build_ids)
                ORDER BY b.group_id, b.app_id, b.build_id, bm.method_id
            ),
            build_changes AS (
                SELECT
                    m.group_id,
                    m.app_id,
                    m.build_id,
                    SUM(m.change_probes_count) AS total_change_probes,
                    SUM(m.change_methods_count) AS total_change_methods,
                    STRING_AGG(m.mask::TEXT, '' ORDER BY m.method_id)::VARBIT AS code_change_mask,
                    STRING_AGG(CASE WHEN m.change_methods_count = 1 THEN '1' ELSE '0' END, '' ORDER BY m.method_id)::VARBIT AS method_change_mask
                FROM build_method_changes m
                GROUP BY m.group_id, m.app_id, m.build_id
                HAVING SUM(m.change_methods_count) > 0
            ),
            method_smart_coverage AS (
                SELECT
                    bm.group_id,
                    bm.app_id,
                    bm.build_id,
                    bm.method_id,
                    BIT_OR(COALESCE(sc.probes, REPEAT('0', m.probes_count::INT)::VARBIT)) AS probes
                FROM metrics.builds b
                JOIN metrics.build_methods bm ON b.group_id = bm.group_id AND b.app_id = bm.app_id AND b.build_id = bm.build_id
                JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id
                LEFT JOIN metrics.method_daily_coverage sc ON sc.group_id = b.group_id AND sc.app_id = b.app_id AND sc.method_id = bm.method_id
                    AND (is_smart_coverage_before_build IS false OR sc.created_at_day <= b.created_at_day)
                    AND (input_coverage_branches IS NULL OR sc.branch = ANY(input_coverage_branches::VARCHAR[]))
                    AND (input_coverage_app_env_ids IS NULL OR sc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
                    AND (input_coverage_test_results IS NULL OR sc.test_result = ANY(input_coverage_test_results::VARCHAR[]))
                    AND (input_coverage_test_project_ids IS NULL OR sc.test_project_id = ANY(input_coverage_test_project_ids::VARCHAR[]))
                    AND (input_coverage_period_from IS NULL OR sc.created_at_day >= input_coverage_period_from)
                WHERE b.build_id = ANY(input_build_ids)
                GROUP BY bm.group_id, bm.app_id, bm.build_id, bm.method_id
            ),
            build_smart_coverage AS (
                SELECT
                    c.group_id,
                    c.app_id,
                    c.build_id,
                    STRING_AGG(c.probes::TEXT, '' ORDER BY c.method_id)::VARBIT AS code_probes,
                    STRING_AGG(CASE WHEN BIT_COUNT(c.probes) > 0 THEN '1' ELSE '0' END, '' ORDER BY c.method_id)::VARBIT AS method_probes
                FROM method_smart_coverage c
                GROUP BY c.group_id, c.app_id, c.build_id
            ),
            builds_with_coverage AS (
                SELECT
                    b.group_id,
                    b.app_id,
                    b.build_id,
                    MIN(b.total_probes) AS total_probes,
                    MIN(b.total_methods) AS total_methods,
                    BIT_COUNT(BIT_OR(ic.code_probes & b.code_ignore_mask)) AS isolated_covered_probes,
                    BIT_COUNT(BIT_OR(ic.method_probes & b.method_ignore_mask)) AS isolated_tested_methods,
                    BIT_COUNT(BIT_OR(
                            (COALESCE(sc.code_probes, REPEAT('0', BIT_LENGTH(b.code_ignore_mask)::INT)::VARBIT)
                                | COALESCE(ic.code_probes, REPEAT('0', BIT_LENGTH(b.code_ignore_mask)::INT)::VARBIT)
                            ) & b.code_ignore_mask
                    )) AS covered_probes,
                    BIT_COUNT(BIT_OR(
                            (COALESCE(sc.method_probes, REPEAT('0', BIT_LENGTH(b.method_ignore_mask)::INT)::VARBIT)
                                 | COALESCE(ic.method_probes, REPEAT('0', BIT_LENGTH(b.method_ignore_mask)::INT)::VARBIT)
                            ) & b.method_ignore_mask
                    )) AS tested_methods,
                    MIN(bc.total_change_probes) AS total_change_probes,
                    MIN(bc.total_change_methods) AS total_change_methods,
                    BIT_COUNT(BIT_OR(ic.code_probes & b.code_ignore_mask & bc.code_change_mask)) AS isolated_covered_change_probes,
                    BIT_COUNT(BIT_OR(ic.method_probes & b.method_ignore_mask & bc.method_change_mask)) AS isolated_tested_change_methods,
                    BIT_COUNT(BIT_OR(
                            (COALESCE(sc.code_probes, REPEAT('0', BIT_LENGTH(b.code_ignore_mask)::INT)::VARBIT)
                                 | COALESCE(ic.code_probes, REPEAT('0', BIT_LENGTH(b.code_ignore_mask)::INT)::VARBIT)
                            ) & b.code_ignore_mask & bc.code_change_mask
                    )) AS covered_change_probes,
                    BIT_COUNT(BIT_OR(
                            (COALESCE(sc.method_probes, REPEAT('0', BIT_LENGTH(b.method_ignore_mask)::INT)::VARBIT)
                                 | COALESCE(ic.method_probes, REPEAT('0', BIT_LENGTH(b.method_ignore_mask)::INT)::VARBIT)
                            ) & b.method_ignore_mask & bc.method_change_mask
                    )) AS tested_change_methods
                FROM metrics.builds b
                LEFT JOIN metrics.build_coverage ic ON ic.group_id = b.group_id AND ic.app_id = b.app_id AND ic.build_id = b.build_id
                    AND (input_coverage_app_env_ids IS NULL OR ic.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
                    AND (input_coverage_test_results IS NULL OR ic.test_result = ANY(input_coverage_test_results::VARCHAR[]))
                    AND (input_coverage_test_project_ids IS NULL OR ic.test_project_id = ANY(input_coverage_test_project_ids::VARCHAR[]))
                    AND (input_coverage_period_from IS NULL OR ic.created_at_day >= input_coverage_period_from)
                LEFT JOIN build_smart_coverage sc ON include_smart_coverage IS TRUE
                    AND sc.group_id = b.group_id AND sc.app_id = b.app_id AND sc.build_id = b.build_id
                LEFT JOIN build_changes bc ON input_baseline_build_ids IS NOT NULL
                    AND bc.group_id = b.group_id AND bc.app_id = b.app_id AND bc.build_id = b.build_id
                WHERE b.build_id = ANY(input_build_ids)
                GROUP BY b.group_id, b.app_id, b.build_id
            )
        SELECT
            c.group_id::VARCHAR,
            c.app_id::VARCHAR,
            c.build_id::VARCHAR,

            c.total_probes::INT,
            c.isolated_covered_probes::INT,
            (c.total_probes - c.isolated_covered_probes)::INT AS isolated_missed_probes,
            COALESCE(c.isolated_covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS isolated_probes_coverage_ratio,
            c.covered_probes::INT AS aggregated_covered_probes,
            (c.total_probes - c.covered_probes)::INT AS aggregated_missed_probes,
            COALESCE(c.covered_probes::FLOAT / COALESCE(c.total_probes, 0), 0.0)::FLOAT AS aggregated_probes_coverage_ratio,

            c.total_methods::INT,
            c.isolated_tested_methods::INT AS isolated_tested_methods,
            (c.total_methods - c.isolated_tested_methods)::INT AS isolated_missed_methods,
            COALESCE(c.isolated_tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS isolated_methods_coverage_ratio,
            c.tested_methods::INT AS aggregated_tested_methods,
            (c.total_methods - c.tested_methods)::INT AS aggregated_missed_methods,
            COALESCE(c.tested_methods::FLOAT / COALESCE(c.total_methods, 0), 0.0)::FLOAT AS aggregated_methods_coverage_ratio,

            c.total_change_probes::INT,
            c.isolated_covered_change_probes::INT,
            (c.total_change_probes - c.isolated_covered_change_probes)::INT AS isolated_missed_change_probes,
            COALESCE(c.isolated_covered_change_probes::FLOAT / COALESCE(c.total_change_probes, 0), 0.0)::FLOAT AS isolated_change_probes_coverage_ratio,
            c.covered_change_probes::INT AS aggregated_covered_change_probes,
            (c.total_change_probes - c.covered_change_probes)::INT AS aggregated_missed_change_probes,
            COALESCE(c.covered_change_probes::FLOAT / COALESCE(c.total_change_probes, 0), 0.0)::FLOAT AS aggregated_change_probes_coverage_ratio,

            c.total_change_methods::INT,
            c.isolated_tested_change_methods::INT AS isolated_tested_change_methods,
            (c.total_change_methods - c.isolated_tested_change_methods)::INT AS isolated_missed_change_methods,
            COALESCE(c.isolated_tested_change_methods::FLOAT / COALESCE(c.total_change_methods, 0), 0.0)::FLOAT AS isolated_change_methods_coverage_ratio,
            c.tested_change_methods::INT AS aggregated_tested_change_methods,
            (c.total_change_methods - c.tested_change_methods)::INT AS aggregated_missed_change_methods,
            COALESCE(c.tested_change_methods::FLOAT / COALESCE(c.total_change_methods, 0), 0.0)::FLOAT AS aggregated_change_methods_coverage_ratio
        FROM builds_with_coverage c
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get last completed tests
-- @param input_group_id: Optional group ID to filter test launches by milestone
-- @param input_release_track_id: Optional release track ID to filter test launches by milestone
-- @param input_milestone_id: Optional milestone ID to filter test launches by milestone
-- @param input_test_project_ids: Optional array of test project IDs to filter test launches
-- @param input_build_ids: Optional array of build IDs to filter test launches
-- @returns TABLE: A table containing last completed tests
DROP FUNCTION IF EXISTS metrics.get_completed_tests CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_completed_tests(
    input_group_id          VARCHAR,
    input_release_track_id  VARCHAR DEFAULT NULL,
    input_milestone_id      VARCHAR DEFAULT NULL,
    input_test_project_ids  VARCHAR[] DEFAULT NULL,
    input_build_ids         VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id            VARCHAR,
    test_project_id     VARCHAR,
    test_definition_id  VARCHAR,
    test_result         VARCHAR,
    test_type           VARCHAR,
    test_session_id     VARCHAR,
    test_launch_id      VARCHAR
)
AS $$
BEGIN
    RETURN QUERY
    SELECT DISTINCT ON (group_id, test_project_id, test_definition_id)
        tl.group_id,
        tl.test_project_id,
        tl.test_definition_id,
        tl.test_result,
        tp.test_type,
        tl.test_session_id,
        tl.test_launch_id
    FROM metrics.test_launches tl
    LEFT JOIN config.test_projects tp
        ON tp.group_id = tl.group_id AND tp.test_project_id = tl.test_project_id
    JOIN metrics.test_session_builds tsb
        ON tsb.group_id = tl.group_id
        AND tsb.test_session_id = tl.test_session_id
    WHERE tl.group_id = input_group_id
        AND (input_test_project_ids IS NULL OR tl.test_project_id = ANY(input_test_project_ids))
        AND (input_build_ids IS NULL OR tsb.build_id = ANY(input_build_ids))
        AND ((input_release_track_id IS NULL AND input_milestone_id IS NULL) OR tsb.build_id IN (
            SELECT ma.build_id
            FROM config.milestone_apps ma
            WHERE ma.group_id = input_group_id
              AND (input_release_track_id IS NULL OR ma.track_id = input_release_track_id)
              AND (input_milestone_id IS NULL OR ma.milestone_id = input_milestone_id)
        ))
    ORDER BY group_id, test_project_id, test_definition_id, created_at DESC;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get last completed tests grouped by build ID
-- @param input_group_id: Optional group ID to filter test launches by milestone
-- @param input_release_track_id: Optional release track ID to filter test launches by milestone
-- @param input_milestone_id: Optional milestone ID to filter test launches by milestone
-- @param input_test_project_ids: Optional array of test project IDs to filter test launches
-- @param input_build_ids: Optional array of build IDs to filter test launches
-- @returns TABLE: A table containing last completed tests
DROP FUNCTION IF EXISTS metrics.get_build_completed_tests CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_build_completed_tests(
    input_group_id          VARCHAR,
    input_release_track_id  VARCHAR DEFAULT NULL,
    input_milestone_id      VARCHAR DEFAULT NULL,
    input_test_project_ids  VARCHAR[] DEFAULT NULL,
    input_build_ids         VARCHAR[] DEFAULT NULL
)
RETURNS TABLE (
    group_id            VARCHAR,
    app_id              VARCHAR,
    build_id            VARCHAR,
    test_project_id     VARCHAR,
    test_definition_id  VARCHAR,
    test_result         VARCHAR,
    test_type           VARCHAR,
    test_session_id     VARCHAR,
    test_launch_id      VARCHAR
)
AS $$
BEGIN
    RETURN QUERY
    SELECT DISTINCT ON (group_id, app_id, build_id, test_project_id, test_definition_id)
        tl.group_id,
        b.app_id,
        tsb.build_id,
        tl.test_project_id,
        tl.test_definition_id,
        tl.test_result,
        tp.test_type,
        tl.test_session_id,
        tl.test_launch_id
    FROM metrics.test_launches tl
    LEFT JOIN config.test_projects tp
        ON tp.group_id = tl.group_id AND tp.test_project_id = tl.test_project_id
    JOIN metrics.test_session_builds tsb
        ON tsb.group_id = tl.group_id
        AND tsb.test_session_id = tl.test_session_id
    JOIN metrics.builds b
        ON b.group_id = tsb.group_id AND b.build_id = tsb.build_id
    WHERE tl.group_id = input_group_id
        AND (input_test_project_ids IS NULL OR tl.test_project_id = ANY(input_test_project_ids))
        AND (input_build_ids IS NULL OR tsb.build_id = ANY(input_build_ids))
        AND ((input_release_track_id IS NULL AND input_milestone_id IS NULL) OR tsb.build_id IN (
            SELECT ma.build_id
            FROM config.milestone_apps ma
            WHERE ma.group_id = input_group_id
              AND (input_release_track_id IS NULL OR ma.track_id = input_release_track_id)
              AND (input_milestone_id IS NULL OR ma.milestone_id = input_milestone_id)
        ))
    ORDER BY tl.group_id, b.app_id, tsb.build_id, tl.test_project_id, tl.test_definition_id, tl.created_at DESC;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get milestone coverage by aggregating builds across all apps in a milestone
-- @param input_group_id: The group ID of the milestone
-- @param input_release_track_id: The release track ID of the milestone
-- @param input_milestone_id: The milestone ID to compute coverage for
-- @param input_baseline_milestone_id: Optional baseline milestone for change/delta comparison
-- @param input_coverage_app_env_ids: Filter coverage by app environment IDs
-- @param input_coverage_branches: Filter smart coverage by branches
-- @param input_coverage_test_results: Filter coverage by test results
-- @param input_coverage_test_project_ids: Filter coverage by test project IDs
-- @param input_coverage_period_from: Filter coverage from this timestamp
-- @param include_smart_coverage: Whether to include aggregated (smart/historical) coverage
-- @returns TABLE: One row with aggregated milestone coverage; empty if the milestone has no apps
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_milestones_with_coverage CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_milestones_with_coverage(
    input_group_id VARCHAR,
    input_release_track_id VARCHAR,
    input_milestone_id VARCHAR,
    input_baseline_milestone_id VARCHAR DEFAULT NULL,

    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_test_results VARCHAR[] DEFAULT NULL,
    input_coverage_test_project_ids VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL,
    include_smart_coverage BOOLEAN DEFAULT TRUE
)
RETURNS TABLE (
    group_id VARCHAR,
    release_track_id VARCHAR,
    milestone_id VARCHAR,

    total_probes BIGINT,
    isolated_covered_probes BIGINT,
    isolated_missed_probes BIGINT,
    isolated_probes_coverage_ratio FLOAT,
    total_methods BIGINT,
    isolated_tested_methods BIGINT,
    isolated_missed_methods BIGINT,
    isolated_methods_coverage_ratio FLOAT,
    aggregated_covered_probes BIGINT,
    aggregated_missed_probes BIGINT,
    aggregated_probes_coverage_ratio FLOAT,
    aggregated_tested_methods BIGINT,
    aggregated_missed_methods BIGINT,
    aggregated_methods_coverage_ratio FLOAT,

    total_change_probes BIGINT,
    isolated_covered_change_probes BIGINT,
    isolated_missed_change_probes BIGINT,
    isolated_change_probes_coverage_ratio FLOAT,
    total_change_methods BIGINT,
    isolated_tested_change_methods BIGINT,
    isolated_missed_change_methods BIGINT,
    isolated_change_methods_coverage_ratio FLOAT,
    aggregated_covered_change_probes BIGINT,
    aggregated_missed_change_probes BIGINT,
    aggregated_change_probes_coverage_ratio FLOAT,
    aggregated_tested_change_methods BIGINT,
    aggregated_missed_change_methods BIGINT,
    aggregated_change_methods_coverage_ratio FLOAT
) AS $$
DECLARE
    _build_ids VARCHAR[];
    _baseline_build_ids VARCHAR[];
BEGIN
    -- Collect build IDs for the target milestone
    SELECT ARRAY_AGG(ma.build_id)
    INTO _build_ids
    FROM config.milestone_apps ma
    WHERE ma.group_id = input_group_id
      AND ma.track_id = input_release_track_id
      AND ma.milestone_id = input_milestone_id;

    -- Return empty result set when the milestone has no apps
    IF _build_ids IS NULL THEN
        RETURN;
    END IF;

    -- Collect build IDs for the baseline milestone when specified
    IF input_baseline_milestone_id IS NOT NULL THEN
        SELECT ARRAY_AGG(ma.build_id)
        INTO _baseline_build_ids
        FROM config.milestone_apps ma
        WHERE ma.group_id = input_group_id
          AND ma.track_id = input_release_track_id
          AND ma.milestone_id = input_baseline_milestone_id;
    END IF;

    RETURN QUERY
        SELECT
            input_group_id::VARCHAR AS group_id,
            input_release_track_id::VARCHAR AS release_track_id,
            input_milestone_id::VARCHAR AS milestone_id,

            -- Total probe/method counts (summed across all milestone apps)
            SUM(b.total_probes)::BIGINT AS total_probes,
            SUM(b.isolated_covered_probes)::BIGINT AS isolated_covered_probes,
            SUM(b.isolated_missed_probes)::BIGINT AS isolated_missed_probes,
            COALESCE(SUM(b.isolated_covered_probes)::FLOAT / NULLIF(SUM(b.total_probes), 0), 0.0)::FLOAT AS isolated_probes_coverage_ratio,
            SUM(b.total_methods)::BIGINT AS total_methods,
            SUM(b.isolated_tested_methods)::BIGINT AS isolated_tested_methods,
            SUM(b.isolated_missed_methods)::BIGINT AS isolated_missed_methods,
            COALESCE(SUM(b.isolated_tested_methods)::FLOAT / NULLIF(SUM(b.total_methods), 0), 0.0)::FLOAT AS isolated_methods_coverage_ratio,

            -- Aggregated (smart/historical) coverage — NULL when include_smart_coverage IS FALSE
            SUM(b.aggregated_covered_probes)::BIGINT AS aggregated_covered_probes,
            SUM(b.aggregated_missed_probes)::BIGINT AS aggregated_missed_probes,
            COALESCE(SUM(b.aggregated_covered_probes)::FLOAT / NULLIF(SUM(b.total_probes), 0), 0.0)::FLOAT AS aggregated_probes_coverage_ratio,
            SUM(b.aggregated_tested_methods)::BIGINT AS aggregated_tested_methods,
            SUM(b.aggregated_missed_methods)::BIGINT AS aggregated_missed_methods,
            COALESCE(SUM(b.aggregated_tested_methods)::FLOAT / NULLIF(SUM(b.total_methods), 0), 0.0)::FLOAT AS aggregated_methods_coverage_ratio,

            -- Change coverage vs baseline — NULL when input_baseline_milestone_id IS NULL
            SUM(b.total_change_probes)::BIGINT AS total_change_probes,
            SUM(b.isolated_covered_change_probes)::BIGINT AS isolated_covered_change_probes,
            SUM(b.isolated_missed_change_probes)::BIGINT AS isolated_missed_change_probes,
            COALESCE(SUM(b.isolated_covered_change_probes)::FLOAT / NULLIF(SUM(b.total_change_probes), 0), 0.0)::FLOAT AS isolated_change_probes_coverage_ratio,
            SUM(b.total_change_methods)::BIGINT AS total_change_methods,
            SUM(b.isolated_tested_change_methods)::BIGINT AS isolated_tested_change_methods,
            SUM(b.isolated_missed_change_methods)::BIGINT AS isolated_missed_change_methods,
            COALESCE(SUM(b.isolated_tested_change_methods)::FLOAT / NULLIF(SUM(b.total_change_methods), 0), 0.0)::FLOAT AS isolated_change_methods_coverage_ratio,

            -- Aggregated change coverage — NULL when include_smart_coverage IS FALSE or no baseline
            SUM(b.aggregated_covered_change_probes)::BIGINT AS aggregated_covered_change_probes,
            SUM(b.aggregated_missed_change_probes)::BIGINT AS aggregated_missed_change_probes,
            COALESCE(SUM(b.aggregated_covered_change_probes)::FLOAT / NULLIF(SUM(b.total_change_probes), 0), 0.0)::FLOAT AS aggregated_change_probes_coverage_ratio,
            SUM(b.aggregated_tested_change_methods)::BIGINT AS aggregated_tested_change_methods,
            SUM(b.aggregated_missed_change_methods)::BIGINT AS aggregated_missed_change_methods,
            COALESCE(SUM(b.aggregated_tested_change_methods)::FLOAT / NULLIF(SUM(b.total_change_methods), 0), 0.0)::FLOAT AS aggregated_change_methods_coverage_ratio
        FROM metrics.get_builds_with_coverage_v3(
            input_build_ids                 := _build_ids,
            input_baseline_build_ids        := _baseline_build_ids,
            input_coverage_app_env_ids      := input_coverage_app_env_ids,
            input_coverage_branches         := input_coverage_branches,
            input_coverage_test_results     := input_coverage_test_results,
            input_coverage_test_project_ids := input_coverage_test_project_ids,
            input_coverage_period_from      := input_coverage_period_from,
            include_smart_coverage          := include_smart_coverage
        ) b;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get changes in methods between two builds of each application
-- @param input_group_id: The group ID
-- @param input_release_track_id: The release track ID for which to retrieve method changes
-- @param input_milestone_id: The milestone ID for which to retrieve method changes
-- @param input_baseline_milestone_id: The baseline milestone ID for comparison
-- @param include_equal: Boolean value indicating whether to include methods that are equal in both builds
-- @param include_deleted: Boolean value indicating whether to include methods that were deleted in the target build
-- @returns TABLE: A table containing changes in methods between the two builds of each application
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_milestone_changes CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_milestone_changes(
    input_group_id VARCHAR,
    input_release_track_id VARCHAR,
    input_milestone_id VARCHAR,
    input_baseline_milestone_id VARCHAR,
    include_equal BOOLEAN DEFAULT FALSE,
    include_deleted BOOLEAN DEFAULT FALSE
) RETURNS TABLE(
    group_id VARCHAR,
    app_id VARCHAR,
    signature VARCHAR,
    class_name VARCHAR,
    method_name VARCHAR,
    method_params VARCHAR,
    return_type VARCHAR,
    change_type VARCHAR
) AS $$
DECLARE
    _build_ids VARCHAR[];
    _baseline_build_ids VARCHAR[];
BEGIN
    -- Collect build IDs for the target milestone
    SELECT ARRAY_AGG(ma.build_id)
    INTO _build_ids
    FROM config.milestone_apps ma
    WHERE ma.group_id = input_group_id
      AND ma.track_id = input_release_track_id
      AND ma.milestone_id = input_milestone_id;

    -- Return empty result set when the milestone has no apps
    IF _build_ids IS NULL THEN
        RETURN;
    END IF;

    -- Collect build IDs for the baseline milestone when specified
    IF input_baseline_milestone_id IS NOT NULL THEN
        SELECT ARRAY_AGG(ma.build_id)
        INTO _baseline_build_ids
        FROM config.milestone_apps ma
        WHERE ma.group_id = input_group_id
          AND ma.track_id = input_release_track_id
          AND ma.milestone_id = input_baseline_milestone_id;
    END IF;

	RETURN QUERY
	WITH changes AS (
	    SELECT
            m.group_id,
            m.app_id,
            m.signature,
            MIN(m.class_name) AS class_name,
            MIN(m.method_name) AS method_name,
            MIN(m.method_params) AS method_params,
            MIN(m.return_type) AS return_type,
            MIN(bm.build_id) AS build_id,
            CASE
				WHEN COUNT(DISTINCT bm.method_id) > 1 THEN 'modified'
                WHEN COUNT(*) > 1 THEN 'equal'
                WHEN MIN(bm.build_id) = ANY(_build_ids) THEN 'new'
                WHEN MIN(bm.build_id) = ANY(_baseline_build_ids) THEN 'deleted'
                ELSE null
            END::VARCHAR AS change_type
        FROM metrics.build_methods bm
        JOIN metrics.methods m ON m.group_id = bm.group_id AND m.app_id = bm.app_id AND m.method_id = bm.method_id AND m.ignore = false
        WHERE bm.group_id = input_group_id
            AND (bm.build_id = ANY(_build_ids) OR bm.build_id = ANY(_baseline_build_ids))
        GROUP BY m.group_id, m.app_id, m.signature
	)
	SELECT
        m.group_id::VARCHAR,
        m.app_id::VARCHAR,
        m.signature::VARCHAR,
        m.class_name::VARCHAR,
        m.method_name::VARCHAR,
        m.method_params::VARCHAR,
        m.return_type::VARCHAR,
        m.change_type::VARCHAR
    FROM changes m
    WHERE true
        -- Filters by changes
        AND (include_equal OR m.change_type <> 'equal')
        AND (include_deleted OR m.change_type <> 'deleted')
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get impacted tests
-- @param input_group_id: Group ID
-- @param input_release_track_id: Release track ID
-- @param input_milestone_id: Milestone ID
-- @param input_baseline_milestone_id: Baseline milestone ID on the same track
-- @returns TABLE: A table containing
DROP FUNCTION IF EXISTS metrics.get_milestone_impacted_tests CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_milestone_impacted_tests(
    input_group_id              VARCHAR,
    input_release_track_id      VARCHAR,
    input_milestone_id          VARCHAR,
    input_baseline_milestone_id VARCHAR,
    input_test_project_ids VARCHAR[] DEFAULT NULL,
    input_test_task_ids VARCHAR[] DEFAULT NULL,
    input_coverage_app_env_ids VARCHAR[] DEFAULT NULL,
    input_coverage_branches VARCHAR[] DEFAULT NULL,
    input_coverage_period_from TIMESTAMP DEFAULT NULL
)
RETURNS TABLE (
    group_id VARCHAR,
    test_project_id VARCHAR,
    test_definition_id VARCHAR,
    impact_status VARCHAR,
    impacted_methods NUMERIC
)
AS $$
BEGIN
    RETURN QUERY
    WITH
    changes AS (
        SELECT
            m.group_id,
            m.app_id,
            m.signature,
            m.change_type
        FROM metrics.get_milestone_changes(
            input_group_id => input_group_id,
            input_release_track_id => input_release_track_id,
            input_milestone_id => input_milestone_id,
            input_baseline_milestone_id => input_baseline_milestone_id,
            include_deleted => true,
            include_equal => false
        ) m
    ),
    impacted_tests AS (
        SELECT
            tc.group_id,
            tc.test_project_id,
            tc.test_definition_id,
            COUNT(DISTINCT tc.signature) AS impacted_methods
        FROM metrics.test_to_code_mapping tc
        JOIN changes changed_m ON changed_m.group_id = tc.group_id AND changed_m.app_id = tc.app_id AND changed_m.signature = tc.signature
        JOIN metrics.test_definitions td ON td.group_id = tc.group_id AND td.test_project_id = tc.test_project_id AND td.test_definition_id = tc.test_definition_id
        WHERE tc.group_id = input_group_id
          -- Filters
          AND (input_coverage_branches IS NULL OR tc.branch = ANY(input_coverage_branches::VARCHAR[]))
          AND (input_coverage_app_env_ids IS NULL OR tc.app_env_id = ANY(input_coverage_app_env_ids::VARCHAR[]))
          AND (input_test_project_ids IS NULL OR td.test_project_id = ANY(input_test_project_ids::VARCHAR[]))
          AND (input_test_task_ids IS NULL OR tc.test_task_id = ANY(input_test_task_ids::VARCHAR[]))
          AND (input_coverage_period_from IS NULL OR tc.created_at_day >= input_coverage_period_from)
        GROUP BY tc.group_id, tc.test_project_id, tc.test_definition_id
    )
    SELECT
        it.group_id::VARCHAR,
        it.test_project_id::VARCHAR,
        it.test_definition_id::VARCHAR,
        'IMPACTED'::VARCHAR AS impact_status,
        it.impacted_methods::NUMERIC
    FROM impacted_tests it
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get milestone apps with coverage, change coverage, and test results per app
-- @param input_group_id: The group ID
-- @param input_release_track_id: The release track ID
-- @param input_milestone_id: The milestone ID whose apps are returned
-- @param input_baseline_milestone_id: Optional baseline milestone on the same track; apps missing from it have no baseline
-- @returns TABLE: One row per milestone app. Change and impacted-test columns are NULL when there is no baseline build
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_milestone_apps CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_milestone_apps(
    input_group_id VARCHAR,
    input_release_track_id VARCHAR,
    input_milestone_id VARCHAR,
    input_baseline_milestone_id VARCHAR DEFAULT NULL
)
RETURNS TABLE (
    app_id VARCHAR,
    build_id VARCHAR,
    baseline_build_id VARCHAR,

    total_probes INT,
    aggregated_covered_probes INT,
    aggregated_probes_coverage_ratio FLOAT,

    total_methods INT,
    aggregated_tested_methods INT,
    aggregated_missed_methods INT,
    aggregated_methods_coverage_ratio FLOAT,

    total_change_probes INT,
    isolated_covered_change_probes INT,
    aggregated_covered_change_probes INT,
    aggregated_missed_change_probes INT,
    aggregated_change_probes_coverage_ratio FLOAT,

    total_change_methods INT,
    aggregated_tested_change_methods INT,
    aggregated_missed_change_methods INT,
    aggregated_change_methods_coverage_ratio FLOAT,

    passed_tests INT,
    failed_tests INT,
    total_tests INT,

    impacted_passed_tests INT,
    impacted_failed_tests INT,
    impacted_missed_tests INT,
    impacted_tests INT
)
AS $$
BEGIN
    RETURN QUERY
    WITH
    milestone_builds AS (
        SELECT
            ma.app_id,
            ma.build_id,
            (ma.milestone_id = input_milestone_id) AS is_target,
            COALESCE(ma.milestone_id = input_baseline_milestone_id, FALSE) AS is_baseline
        FROM config.milestone_apps ma
        WHERE ma.group_id = input_group_id
          AND ma.track_id = input_release_track_id
          AND (ma.milestone_id = input_milestone_id OR ma.milestone_id = input_baseline_milestone_id)
    ),
    apps AS (
        SELECT
            t.app_id,
            t.build_id,
            b.build_id AS baseline_build_id
        FROM milestone_builds t
        LEFT JOIN milestone_builds b ON b.app_id = t.app_id AND b.is_baseline
        WHERE t.is_target
    ),
    build_arrays AS (
        SELECT
            ARRAY_AGG(mb.build_id) FILTER (WHERE mb.is_target)::VARCHAR[]   AS build_ids,
            ARRAY_AGG(mb.build_id) FILTER (WHERE mb.is_baseline)::VARCHAR[] AS baseline_build_ids
        FROM milestone_builds mb
    ),
    coverage AS (
        SELECT
            bc.app_id,
            bc.build_id,
            bc.total_probes,
            bc.aggregated_covered_probes,
            bc.aggregated_probes_coverage_ratio,
            bc.total_methods,
            bc.aggregated_tested_methods,
            bc.aggregated_missed_methods,
            bc.aggregated_methods_coverage_ratio,
            bc.total_change_probes,
            bc.isolated_covered_change_probes,
            bc.aggregated_covered_change_probes,
            bc.aggregated_missed_change_probes,
            bc.aggregated_change_probes_coverage_ratio,
            bc.total_change_methods,
            bc.aggregated_tested_change_methods,
            bc.aggregated_missed_change_methods,
            bc.aggregated_change_methods_coverage_ratio
        FROM build_arrays ba
        CROSS JOIN LATERAL metrics.get_builds_with_coverage_v3(
            input_build_ids                 := ba.build_ids,
            input_baseline_build_ids        := ba.baseline_build_ids
        ) bc
    ),
    completed AS (
        SELECT
            bct.app_id,
            bct.test_project_id,
            bct.test_definition_id,
            bct.test_result
        FROM metrics.get_build_completed_tests(
            input_group_id => input_group_id,
            input_release_track_id => input_release_track_id,
            input_milestone_id => input_milestone_id
        ) bct
    ),
    test_counts AS (
        SELECT
            c.app_id,
            COUNT(*) FILTER (WHERE c.test_result = 'PASSED')::INT AS passed_tests,
            COUNT(*) FILTER (WHERE c.test_result = 'FAILED')::INT AS failed_tests,
            COUNT(*)::INT                                         AS total_tests
        FROM completed c
        GROUP BY c.app_id
    ),
    impacted AS (
        SELECT DISTINCT
            ch.app_id,
            tc.test_project_id,
            tc.test_definition_id
        FROM metrics.get_milestone_changes(
            input_group_id              => input_group_id,
            input_release_track_id      => input_release_track_id,
            input_milestone_id          => input_milestone_id,
            input_baseline_milestone_id => input_baseline_milestone_id,
            include_deleted             => true,
            include_equal               => false
        ) ch
        JOIN metrics.test_to_code_mapping tc ON tc.group_id = ch.group_id
            AND tc.app_id = ch.app_id
            AND tc.signature = ch.signature
        WHERE input_baseline_milestone_id IS NOT NULL
    ),
    impacted_counts AS (
        SELECT
            i.app_id,
            COUNT(*) FILTER (WHERE c.test_result = 'PASSED')::INT  AS impacted_passed_tests,
            COUNT(*) FILTER (WHERE c.test_result = 'FAILED')::INT  AS impacted_failed_tests,
            COUNT(*) FILTER (WHERE c.test_result IS NULL)::INT     AS impacted_missed_tests,
            COUNT(*)::INT                                          AS impacted_tests
        FROM impacted i
        LEFT JOIN completed c ON c.app_id = i.app_id
            AND c.test_project_id = i.test_project_id
            AND c.test_definition_id = i.test_definition_id
        GROUP BY i.app_id
    )
    SELECT
        a.app_id::VARCHAR,
        a.build_id::VARCHAR,
        a.baseline_build_id::VARCHAR,

        cov.total_probes::INT,
        cov.aggregated_covered_probes::INT,
        cov.aggregated_probes_coverage_ratio::FLOAT,

        cov.total_methods::INT,
        cov.aggregated_tested_methods::INT,
        cov.aggregated_missed_methods::INT,
        cov.aggregated_methods_coverage_ratio::FLOAT,

        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.total_change_probes END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.isolated_covered_change_probes END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_covered_change_probes END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_missed_change_probes END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_change_probes_coverage_ratio END::FLOAT,

        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.total_change_methods END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_tested_change_methods END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_missed_change_methods END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN cov.aggregated_change_methods_coverage_ratio END::FLOAT,

        tcn.passed_tests::INT,
        tcn.failed_tests::INT,
        tcn.total_tests::INT,

        CASE WHEN a.baseline_build_id IS NOT NULL THEN COALESCE(ic.impacted_passed_tests, 0) END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN COALESCE(ic.impacted_failed_tests, 0) END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN COALESCE(ic.impacted_missed_tests, 0) END::INT,
        CASE WHEN a.baseline_build_id IS NOT NULL THEN COALESCE(ic.impacted_tests, 0) END::INT
    FROM apps a
    LEFT JOIN coverage cov ON cov.app_id = a.app_id AND cov.build_id = a.build_id
    LEFT JOIN test_counts tcn ON tcn.app_id = a.app_id
    LEFT JOIN impacted_counts ic ON ic.app_id = a.app_id
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;

-----------------------------------------------------------------
-- Function to get milestone test projects with overall and impact test statistics
-- @param input_group_id: The group ID
-- @param input_release_track_id: The release track ID
-- @param input_milestone_id: The milestone ID whose test projects are returned
-- @param input_baseline_milestone_id: Optional baseline milestone on the same track; impact statistics are NULL without it
-- @returns TABLE: One row per test project attached to the milestone
-----------------------------------------------------------------
DROP FUNCTION IF EXISTS metrics.get_milestone_test_projects CASCADE;
CREATE OR REPLACE FUNCTION metrics.get_milestone_test_projects(
    input_group_id VARCHAR,
    input_release_track_id VARCHAR,
    input_milestone_id VARCHAR,
    input_baseline_milestone_id VARCHAR DEFAULT NULL
)
RETURNS TABLE (
    test_project_id VARCHAR,
    test_type VARCHAR,
    affected_app_count INT,

    total_tests INT,
    passed_tests INT,
    failed_tests INT,

    impacted_tests INT,
    impacted_passed_tests INT,
    impacted_failed_tests INT,
    impacted_missed_tests INT
)
AS $$
BEGIN
    RETURN QUERY
    WITH
    projects AS (
        SELECT
            mtp.test_project_id,
            COALESCE(tp.test_type, 'other')::VARCHAR AS test_type
        FROM config.milestone_test_projects mtp
        JOIN config.test_projects tp ON tp.group_id = mtp.group_id AND tp.test_project_id = mtp.test_project_id
        WHERE mtp.group_id = input_group_id
            AND mtp.track_id = input_release_track_id
            AND mtp.milestone_id = input_milestone_id
    ),
    affected_apps AS (
        SELECT
            ts.test_project_id,
            COUNT(DISTINCT ma.app_id)::INT AS affected_app_count
        FROM config.milestone_apps ma
        JOIN metrics.test_session_builds tsb ON tsb.group_id = ma.group_id AND tsb.build_id = ma.build_id
        JOIN metrics.test_sessions ts ON ts.group_id = tsb.group_id AND ts.test_session_id = tsb.test_session_id
        WHERE ma.group_id = input_group_id
            AND ma.track_id = input_release_track_id
            AND ma.milestone_id = input_milestone_id
        GROUP BY ts.test_project_id
    ),
    completed AS (
        SELECT
            ct.test_project_id,
            ct.test_definition_id,
            ct.test_result
        FROM metrics.get_completed_tests(
            input_group_id         => input_group_id,
            input_release_track_id => input_release_track_id,
            input_milestone_id     => input_milestone_id
        ) ct
    ),
    test_counts AS (
        SELECT
            c.test_project_id,
            COUNT(*) FILTER (WHERE c.test_result = 'PASSED')::INT AS passed_tests,
            COUNT(*) FILTER (WHERE c.test_result = 'FAILED')::INT AS failed_tests,
            COUNT(*)::INT                                         AS total_tests
        FROM completed c
        GROUP BY c.test_project_id
    ),
    impacted AS (
        SELECT
            it.test_project_id,
            it.test_definition_id
        FROM metrics.get_milestone_impacted_tests(
            input_group_id              => input_group_id,
            input_release_track_id      => input_release_track_id,
            input_milestone_id          => input_milestone_id,
            input_baseline_milestone_id => input_baseline_milestone_id
        ) it
        WHERE input_baseline_milestone_id IS NOT NULL
    ),
    impact_counts AS (
        SELECT
            i.test_project_id,
            COUNT(*) FILTER (WHERE c.test_result = 'PASSED')::INT AS impacted_passed_tests,
            COUNT(*) FILTER (WHERE c.test_result = 'FAILED')::INT AS impacted_failed_tests,
            COUNT(*) FILTER (WHERE c.test_result IS NULL)::INT    AS impacted_missed_tests,
            COUNT(*)::INT                                         AS impacted_tests
        FROM impacted i
        LEFT JOIN completed c ON c.test_project_id = i.test_project_id
            AND c.test_definition_id = i.test_definition_id
        GROUP BY i.test_project_id
    )
    SELECT
        p.test_project_id::VARCHAR,
        p.test_type::VARCHAR,
        COALESCE(aa.affected_app_count, 0)::INT,

        COALESCE(tc.total_tests, 0)::INT,
        COALESCE(tc.passed_tests, 0)::INT,
        COALESCE(tc.failed_tests, 0)::INT,

        CASE WHEN input_baseline_milestone_id IS NOT NULL THEN COALESCE(ic.impacted_tests, 0) END::INT,
        CASE WHEN input_baseline_milestone_id IS NOT NULL THEN COALESCE(ic.impacted_passed_tests, 0) END::INT,
        CASE WHEN input_baseline_milestone_id IS NOT NULL THEN COALESCE(ic.impacted_failed_tests, 0) END::INT,
        CASE WHEN input_baseline_milestone_id IS NOT NULL THEN COALESCE(ic.impacted_missed_tests, 0) END::INT
    FROM projects p
    LEFT JOIN affected_apps aa ON aa.test_project_id = p.test_project_id
    LEFT JOIN test_counts tc ON tc.test_project_id = p.test_project_id
    LEFT JOIN impact_counts ic ON ic.test_project_id = p.test_project_id
    ORDER BY p.test_project_id
    ;
END;
$$ LANGUAGE plpgsql STABLE PARALLEL SAFE;