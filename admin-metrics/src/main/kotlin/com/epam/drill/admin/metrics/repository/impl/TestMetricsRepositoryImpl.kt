/**
 * Copyright 2020 - 2022 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.epam.drill.admin.metrics.repository.impl

import com.epam.drill.admin.metrics.config.MetricsDatabaseConfig.transaction
import com.epam.drill.admin.metrics.config.SqlBuilder
import com.epam.drill.admin.metrics.config.executeQueryReturnMap
import com.epam.drill.admin.metrics.config.executeUpdate
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.TestMetricsRepository
import com.epam.drill.admin.metrics.util.sqlSortDirection
import com.epam.drill.admin.metrics.views.TestImpactStatus
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class TestMetricsRepositoryImpl : TestMetricsRepository {

    override suspend fun getAppTestTags(
        groupId: String,
        appId: String,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<String> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tag AS test_tag
            FROM metrics.test_definitions td
            JOIN metrics.test_launches tl
                ON tl.group_id = td.group_id
                AND tl.test_definition_id = td.test_definition_id
            JOIN metrics.test_session_builds tsb
                ON tsb.group_id = tl.group_id
                AND tsb.test_session_id = tl.test_session_id
            JOIN metrics.builds b
                ON b.group_id = tsb.group_id
                AND b.build_id = tsb.build_id
            CROSS JOIN LATERAL unnest(td.test_tags) AS tag
            WHERE b.group_id = ? AND b.app_id = ?
              AND tag IS NOT NULL AND tag <> ''
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND tag ILIKE ?", query, transform = { "%$it%" })
            append(" ORDER BY tag ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }.map { it["test_tag"] as String }
    }

    override suspend fun getAppTestTagsCount(groupId: String, appId: String, query: String?): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(DISTINCT tag) AS total
            FROM metrics.test_definitions td
            JOIN metrics.test_launches tl
                ON tl.group_id = td.group_id
                AND tl.test_definition_id = td.test_definition_id
            JOIN metrics.test_session_builds tsb
                ON tsb.group_id = tl.group_id
                AND tsb.test_session_id = tl.test_session_id
            JOIN metrics.builds b
                ON b.group_id = tsb.group_id
                AND b.build_id = tsb.build_id
            CROSS JOIN LATERAL unnest(td.test_tags) AS tag
            WHERE b.group_id = ? AND b.app_id = ?
              AND tag IS NOT NULL AND tag <> ''
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND tag ILIKE ?", query, transform = { "%$it%" })
        }.firstOrNull()?.get("total").let(::totalAsLong)
    }

    override suspend fun getBuildTestSessionStats(buildId: String): Map<String, Any?> = transaction {
        executeQueryReturnMap(
            """
            SELECT
                COUNT(DISTINCT tsb.test_session_id) AS session_count,
                COUNT(tl.test_launch_id) AS test_run_count
            FROM metrics.test_session_builds tsb
            LEFT JOIN metrics.test_launches tl
                ON tl.group_id = tsb.group_id
                AND tl.test_session_id = tsb.test_session_id
            WHERE tsb.build_id = ?
            """.trimIndent(),
            buildId
        ).firstOrNull() ?: mapOf(
            "session_count" to 0,
            "test_run_count" to 0
        )
    }

    override suspend fun getGroupTestSessions(
        groupId: String,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveTestSessionOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT
                tss.group_id,
                tss.test_session_id,
                tss.test_task_id,
                tss.test_project_id,
                tss.session_started_at,
                tss.created_by,
                tss.test_definitions,
                tss.test_launches,
                tss.result,
                tss.test_duration,
                metrics.format_duration(tss.test_duration::bigint) AS test_duration_formatted,
                tss.failed,
                tss.passed,
                tss.skipped,
                tss.smart_skipped,
                tss.success,
                tss.success_rate,
                tss.time_saved,
                metrics.format_duration_rounded(tss.time_saved::bigint) AS time_saved_formatted
            FROM metrics.test_sessions_with_statistics tss
            WHERE tss.group_id = ?
                AND EXISTS (
                    SELECT 1
                    FROM metrics.test_session_builds tsb
                    WHERE tsb.group_id = tss.group_id
                        AND tsb.test_session_id = tss.test_session_id
                )
                """.trimIndent(),
                groupId,
            )
            appendTestSessionFilters(testTaskIds, createdBys, results, testProjectIds)
            append(" ORDER BY $orderBy ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getGroupTestSessionsCount(
        groupId: String,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS total
            FROM metrics.test_sessions_with_statistics tss
            WHERE tss.group_id = ?
                AND EXISTS (
                    SELECT 1
                    FROM metrics.test_session_builds tsb
                    WHERE tsb.group_id = tss.group_id
                        AND tsb.test_session_id = tss.test_session_id
                )
                """.trimIndent(),
                groupId,
            )
            appendTestSessionFilters(testTaskIds, createdBys, results, testProjectIds)
        }.firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getBuildTestSessions(
        groupId: String,
        buildId: String,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveTestSessionOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsb.group_id,
                tsb.app_id,
                tsb.build_id,
                tss.test_session_id,
                tss.test_task_id,
                tss.test_project_id,
                tss.session_started_at,
                tss.created_by,
                tss.test_definitions,
                tss.test_launches,
                tss.result,
                tss.test_duration,
                metrics.format_duration(tss.test_duration::bigint) AS test_duration_formatted,
                tss.failed,
                tss.passed,
                tss.skipped,
                tss.smart_skipped,
                tss.success,
                tss.success_rate,
                tss.time_saved,
                metrics.format_duration_rounded(tss.time_saved::bigint) AS time_saved_formatted
            FROM metrics.test_session_builds tsb
            JOIN metrics.test_sessions_with_statistics tss
                ON tss.group_id = tsb.group_id
                AND tss.test_session_id = tsb.test_session_id
            WHERE tsb.group_id = ?
                AND tsb.build_id = ?
                """.trimIndent(),
                groupId,
                buildId,
            )
            appendTestSessionFilters(testTaskIds, createdBys, results, testProjectIds)
            append(" ORDER BY $orderBy ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getBuildTestSessionsCount(
        groupId: String,
        buildId: String,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS total
            FROM metrics.test_session_builds tsb
            JOIN metrics.test_sessions_with_statistics tss
                ON tss.group_id = tsb.group_id
                AND tss.test_session_id = tsb.test_session_id
            WHERE tsb.group_id = ?
                AND tsb.build_id = ?
                """.trimIndent(),
                groupId,
                buildId,
            )
            appendTestSessionFilters(testTaskIds, createdBys, results, testProjectIds)
        }.firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getAllTestSessionBuilds(
        groupId: String,
        testSessionId: String
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsb.app_id,
                tsb.build_id    
            FROM metrics.test_session_builds tsb   
            WHERE tsb.group_id = ?
                AND tsb.test_session_id = ?
                """.trimIndent(),
                groupId,
                testSessionId,
            )
        }
    }

    override suspend fun getTestSessionBuilds(
        groupId: String,
        testSessionId: String,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsb.app_id,
                tsb.build_id,
                bws.build_version,
                bws.branch,
                COALESCE(cov.covered_probes, 0) AS covered_probes,
                COALESCE(cov.total_probes, 0) AS total_probes,
                COALESCE(cov.tested_methods, 0) AS covered_methods,
                COALESCE(cov.total_methods, 0) AS total_methods
            FROM metrics.test_session_builds tsb
            LEFT JOIN metrics.builds bws
                ON bws.group_id = tsb.group_id
                AND bws.app_id = tsb.app_id
                AND bws.build_id = tsb.build_id
            LEFT JOIN metrics.get_builds_with_coverage_by_test_session(
                input_build_id => tsb.build_id,
                input_test_session_id => tsb.test_session_id
            ) cov ON TRUE
            WHERE tsb.group_id = ?
                AND tsb.test_session_id = ?
            ORDER BY tsb.app_id, bws.build_version NULLS LAST, tsb.build_id
                """.trimIndent(),
                groupId,
                testSessionId,
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getTestSessionBuildsCount(
        groupId: String,
        testSessionId: String,
    ): Long = transaction {
        executeQueryReturnMap(
            """
            SELECT COUNT(*) AS total
            FROM metrics.test_session_builds tsb
            WHERE tsb.group_id = ?
                AND tsb.test_session_id = ?
            """.trimIndent(),
            groupId,
            testSessionId,
        ).firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getTestSessionTestTaskIds(groupId: String, buildId: String?): List<String> =
        getTestSessionDistinctValues(groupId, buildId, TestSessionDistinctColumn.TEST_TASK_ID)

    override suspend fun getTestSessionCreatedBys(groupId: String, buildId: String?): List<String> =
        getTestSessionDistinctValues(groupId, buildId, TestSessionDistinctColumn.CREATED_BY)

    override suspend fun getTestSessionResults(groupId: String, buildId: String?): List<String> =
        getTestSessionDistinctValues(groupId, buildId, TestSessionDistinctColumn.RESULT)

    override suspend fun getTestSessionFilterValues(
        groupId: String,
        buildId: String?,
        field: String,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<String> = getTestSessionDistinctValues(
        groupId = groupId,
        buildId = buildId,
        column = testSessionFilterField(field),
        query = query,
        offset = offset,
        limit = limit,
    )

    override suspend fun getTestSessionFilterValuesCount(
        groupId: String,
        buildId: String?,
        field: String,
        query: String?,
    ): Long = getTestSessionDistinctValuesCount(
        groupId = groupId,
        buildId = buildId,
        column = testSessionFilterField(field),
        query = query,
    )

    override suspend fun testSessionExists(groupId: String, testSessionId: String): Boolean = transaction {
        executeQueryReturnMap(
            """
            SELECT 1
            FROM metrics.test_sessions
            WHERE group_id = ? AND test_session_id = ?
            LIMIT 1
            """.trimIndent(),
            groupId,
            testSessionId
        ).isNotEmpty()
    }

    override suspend fun testSessionBuildExists(
        groupId: String,
        testSessionId: String,
        buildId: String,
    ): Boolean = transaction {
        executeQueryReturnMap(
            """
            SELECT 1
            FROM metrics.test_session_builds
            WHERE group_id = ? AND test_session_id = ? AND build_id = ?
            LIMIT 1
            """.trimIndent(),
            groupId,
            testSessionId,
            buildId
        ).isNotEmpty()
    }

    override suspend fun getTestSessionDetail(
        groupId: String,
        testSessionId: String,
        buildId: String?,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsb.group_id,
                tsb.app_id,
                tsb.build_id,
                bws.build_version,
                bws.branch,
                tss.test_session_id,
                tss.test_task_id,
                tss.test_project_id,
                tss.session_started_at,
                tss.created_by,
                tss.test_definitions,
                tss.test_launches,
                tss.result,
                tss.test_duration,
                metrics.format_duration(tss.test_duration::bigint) AS test_duration_formatted,
                tss.failed,
                tss.passed,
                tss.skipped,
                tss.smart_skipped,
                tss.success,
                tss.success_rate,
                tss.time_saved,
                metrics.format_duration_rounded(tss.time_saved::bigint) AS time_saved_formatted
            FROM metrics.test_session_builds tsb
            JOIN metrics.test_sessions_with_statistics tss
                ON tss.group_id = tsb.group_id
                AND tss.test_session_id = tsb.test_session_id
            LEFT JOIN metrics.builds bws
                ON bws.group_id = tsb.group_id
                AND bws.app_id = tsb.app_id
                AND bws.build_id = tsb.build_id
            WHERE tsb.group_id = ?
                AND tsb.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendOptional(" AND tsb.build_id = ?", buildId)
            append(" ORDER BY tsb.build_id LIMIT 1 ")
        }.firstOrNull()
    }

    override suspend fun getTestSessionCoverageSummary(
        buildId: String,
        testSessionId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap(
            """
            SELECT
                total_probes,
                covered_probes,
                missed_probes,
                total_methods,
                tested_methods,
                missed_methods
            FROM metrics.get_builds_with_coverage_by_test_session(
                input_build_id => ?,
                input_test_session_id => ?
            )
            """.trimIndent(),
            buildId,
            testSessionId
        ).firstOrNull()
    }

    override suspend fun getTestDefinitionCoverageSummary(
        buildId: String,
        testSessionId: String,
        testDefinitionId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap(
            """
            SELECT
                total_probes,
                covered_probes,
                missed_probes,
                total_methods,
                tested_methods,
                missed_methods
            FROM metrics.get_builds_with_coverage_by_test_definition(
                input_build_id => ?,
                input_test_session_id => ?,
                input_test_definition_id => ?
            )
            """.trimIndent(),
            buildId,
            testSessionId,
            testDefinitionId,
        ).firstOrNull()
    }

    override suspend fun getTestSessionDefinitions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsd.test_definition_id,
                tsd.test_name,
                tsd.test_path,
                tsd.test_runner,
                tsd.test_result,
                tsd.test_launches,
                tsd.test_project_id
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestSessionDefinitionsWhere(buildId, query)
            append(" ORDER BY tsd.test_path, tsd.test_name ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getTestSessionDefinitionsCount(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        query: String?,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS total
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestSessionDefinitionsWhere(buildId, query)
        }.firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getTestLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveTestLaunchesOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT
                tsd.test_definition_id,
                tsd.test_name,
                tsd.test_path,
                tsd.test_runner,
                tsd.test_tags,
                tsd.test_launches,
                tsd.test_duration_sum AS test_duration,
                tsd.test_duration_sum_formatted AS test_duration_formatted,
                tsd.test_result
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, testNames, testResults, testTags)
            append(" ORDER BY $orderBy ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getTestLaunchesCount(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS total
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, testNames, testResults, testTags)
        }.firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getTestLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
    ): Map<String, List<String>> = transaction {
        val names = executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tsd.test_name AS value
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, emptyList(), emptyList(), emptyList())
            append(" AND tsd.test_name IS NOT NULL AND tsd.test_name <> '' ORDER BY 1")
        }.mapNotNull { it["value"] as? String }

        val results = executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tsd.test_result AS value
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, emptyList(), emptyList(), emptyList())
            append(" AND tsd.test_result IS NOT NULL AND tsd.test_result <> '' ORDER BY 1")
        }.mapNotNull { it["value"] as? String }

        val tags = executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tag AS value
            FROM metrics.test_session_definitions tsd
            JOIN metrics.test_sessions ts
                ON ts.group_id = ?
                AND ts.test_session_id = tsd.test_session_id
            CROSS JOIN LATERAL unnest(COALESCE(tsd.test_tags, ARRAY[]::varchar[])) AS tag
            WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, emptyList(), emptyList(), emptyList())
            append(" AND tag IS NOT NULL AND tag <> '' ORDER BY 1")
        }.mapNotNull { it["value"] as? String }

        mapOf(
            "testNames" to names,
            "testTags" to tags,
            "testResults" to results,
        )
    }

    override suspend fun getTestLaunchRowNumber(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        testLaunchId: String,
    ): Long? = transaction {
        val orderBy = resolveTestLaunchesOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT ranked.rn
            FROM (
                SELECT
                    tsd.test_definition_id,
                    ROW_NUMBER() OVER (ORDER BY $orderBy) AS rn
                FROM metrics.test_session_definitions tsd
                JOIN metrics.test_sessions ts
                    ON ts.group_id = ?
                    AND ts.test_session_id = tsd.test_session_id
                WHERE tsd.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestLaunchesWhere(buildId, path, testNames, testResults, testTags)
            append(") ranked WHERE ranked.test_definition_id = ?", testLaunchId)
        }.firstOrNull()?.let { rowNumber(it["rn"]) }
    }

    override suspend fun getTestFileLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        testPaths: List<String>,
        results: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveTestFileLaunchesOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT
                tfl.test_path,
                tfl.test_definitions,
                tfl.test_launches,
                tfl.result,
                tfl.failed,
                tfl.passed,
                tfl.skipped,
                tfl.smart_skipped,
                tfl.success,
                tfl.test_duration,
                metrics.format_duration(tfl.test_duration::bigint) AS test_duration_formatted,
                tfl.success_rate
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestFileLaunchesWhere(testPaths, results)
            append(" ORDER BY $orderBy ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getTestFileLaunchesCount(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        testPaths: List<String>,
        results: List<String>,
    ): Long = transaction {
        if (buildId != null && !testSessionBuildExists(groupId, testSessionId, buildId)) {
            return@transaction 0L
        }
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS total
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestFileLaunchesWhere(testPaths, results)
        }.firstOrNull()?.get("total")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getTestFileLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
    ): Map<String, List<String>> = transaction {
        val testPaths = executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tfl.test_path AS value
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                AND tfl.test_path IS NOT NULL AND tfl.test_path <> ''
            ORDER BY 1
                """.trimIndent(), groupId, testSessionId
            )
        }.mapNotNull { it["value"] as? String }

        val results = executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tfl.result AS value
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                AND tfl.result IS NOT NULL AND tfl.result <> ''
            ORDER BY 1
                """.trimIndent(), groupId, testSessionId
            )
        }.mapNotNull { it["value"] as? String }

        mapOf(
            "testPaths" to testPaths,
            "results" to results,
        )
    }

    override suspend fun getTestFileLaunchFilterValues(
        groupId: String,
        testSessionId: String,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<String> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT tfl.test_path AS value
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                AND tfl.test_path IS NOT NULL AND tfl.test_path <> ''
                """.trimIndent(), groupId, testSessionId
            )
            appendOptional(" AND tfl.test_path ILIKE ?", query, transform = { "%$it%" })
            append(" ORDER BY 1 ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }.mapNotNull { it["value"] as? String }
    }

    override suspend fun getTestFileLaunchFilterValuesCount(
        groupId: String,
        testSessionId: String,
        query: String?,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(DISTINCT tfl.test_path) AS total
            FROM metrics.test_file_launches_with_statistics tfl
            WHERE tfl.group_id = ?
                AND tfl.test_session_id = ?
                AND tfl.test_path IS NOT NULL AND tfl.test_path <> ''
                """.trimIndent(), groupId, testSessionId
            )
            appendOptional(" AND tfl.test_path ILIKE ?", query, transform = { "%$it%" })
        }.firstOrNull()?.get("total").let(::totalAsLong)
    }

    override suspend fun getTestFileLaunchRowNumber(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        testPaths: List<String>,
        results: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        path: String,
    ): Long? = transaction {
        if (buildId != null && !testSessionBuildExists(groupId, testSessionId, buildId)) {
            return@transaction null
        }
        val orderBy = resolveTestFileLaunchesOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
            SELECT ranked.rn
            FROM (
                SELECT
                    tfl.test_path,
                    ROW_NUMBER() OVER (ORDER BY $orderBy) AS rn
                FROM metrics.test_file_launches_with_statistics tfl
                WHERE tfl.group_id = ?
                    AND tfl.test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            appendTestFileLaunchesWhere(testPaths, results)
            append(") ranked WHERE ranked.test_path = ?", path)
        }.firstOrNull()?.let { rowNumber(it["rn"]) }
    }

    private fun rowNumber(value: Any?): Long? = when (value) {
        is Long -> value
        is Number -> value.toLong()
        else -> null
    }

    private fun SqlBuilder.appendTestSessionDefinitionsWhere(
        buildId: String?,
        query: String?,
    ) {
        val pattern = query?.takeIf { it.isNotBlank() }?.let { "%$it%" }
        appendOptional(
            " AND (tsd.test_definition_id ILIKE ? OR tsd.test_name ILIKE ? OR COALESCE(tsd.test_path, '') ILIKE ?)",
            pattern,
            pattern,
            pattern,
        )
        if (buildId != null) {
            append(
                """
                 AND EXISTS (
                    SELECT 1
                    FROM metrics.test_session_builds tsb
                    WHERE tsb.group_id = ts.group_id
                        AND tsb.test_session_id = ts.test_session_id
                        AND tsb.build_id = ?
                )
                """.trimIndent(), buildId
            )
        }
    }

    private fun SqlBuilder.appendTestLaunchesWhere(
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
    ) {
        appendOptional(" AND tsd.test_path = ?", path)
        appendOptional(" AND tsd.test_name = ANY(?)", testNames)
        appendOptional(" AND tsd.test_result = ANY(?)", testResults)
        appendOptional(" AND tsd.test_tags && ?::varchar[]", testTags)
        if (buildId != null) {
            append(
                """
                 AND EXISTS (
                    SELECT 1
                    FROM metrics.test_session_builds tsb
                    WHERE tsb.group_id = ts.group_id
                        AND tsb.test_session_id = ts.test_session_id
                        AND tsb.build_id = ?
                )
                """.trimIndent(), buildId
            )
        }
    }

    private fun SqlBuilder.appendTestFileLaunchesWhere(
        testPaths: List<String>,
        results: List<String>,
    ) {
        appendOptional(" AND tfl.test_path = ANY(?)", testPaths)
        appendOptional(" AND tfl.result = ANY(?)", results)
    }

    private fun resolveTestFileLaunchesOrderBy(sortBy: String?, sortOrder: SortOrder?): String {
        val direction = sqlSortDirection(sortOrder, default = SortOrder.ASC)
        return when (sortBy) {
            "testDefinitions" -> "tfl.test_definitions $direction NULLS LAST, tfl.test_path ASC"
            "testLaunches" -> "tfl.test_launches $direction NULLS LAST, tfl.test_path ASC"
            "passed" -> "tfl.passed $direction NULLS LAST, tfl.test_path ASC"
            "failed" -> "tfl.failed $direction NULLS LAST, tfl.test_path ASC"
            "skipped" -> "tfl.skipped $direction NULLS LAST, tfl.test_path ASC"
            "smartSkipped" -> "tfl.smart_skipped $direction NULLS LAST, tfl.test_path ASC"
            "testDuration" -> "tfl.test_duration $direction NULLS LAST, tfl.test_path ASC"
            "successRate" -> "tfl.success_rate $direction NULLS LAST, tfl.test_path ASC"
            else -> "tfl.test_path ASC"
        }
    }

    private fun resolveTestLaunchesOrderBy(sortBy: String?, sortOrder: SortOrder?): String {
        val direction = sqlSortDirection(sortOrder, default = SortOrder.ASC)
        return when (sortBy) {
            "testLaunches" -> "tsd.test_launches $direction NULLS LAST, tsd.test_path ASC, tsd.test_name ASC"
            "testDuration" -> "tsd.test_duration_sum $direction NULLS LAST, tsd.test_path ASC, tsd.test_name ASC"
            else -> "tsd.test_path ASC, tsd.test_name ASC"
        }
    }

    private enum class TestSessionDistinctColumn {
        TEST_TASK_ID,
        CREATED_BY,
        RESULT,
        TEST_PROJECT_ID,
    }

    private fun testSessionFilterField(field: String): TestSessionDistinctColumn = when (field) {
        "testTaskIds" -> TestSessionDistinctColumn.TEST_TASK_ID
        "createdBys" -> TestSessionDistinctColumn.CREATED_BY
        "results" -> TestSessionDistinctColumn.RESULT
        "testProjectIds" -> TestSessionDistinctColumn.TEST_PROJECT_ID
        else -> throw IllegalArgumentException(
            "Invalid field '$field'. Allowed values: testTaskIds, createdBys, results, testProjectIds"
        )
    }

    private fun testSessionDistinctColumnSql(column: TestSessionDistinctColumn): String = when (column) {
        TestSessionDistinctColumn.TEST_TASK_ID -> "tss.test_task_id"
        TestSessionDistinctColumn.CREATED_BY -> "tss.created_by"
        TestSessionDistinctColumn.RESULT -> "tss.result"
        TestSessionDistinctColumn.TEST_PROJECT_ID -> "tss.test_project_id"
    }

    private suspend fun getTestSessionDistinctValues(
        groupId: String,
        buildId: String?,
        column: TestSessionDistinctColumn,
        query: String? = null,
        offset: Int? = null,
        limit: Int? = null,
    ): List<String> = transaction {
        val sqlColumn = testSessionDistinctColumnSql(column)
        executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT $sqlColumn AS value
            FROM metrics.test_session_builds tsb
            JOIN metrics.test_sessions_with_statistics tss
                ON tss.group_id = tsb.group_id
                AND tss.test_session_id = tsb.test_session_id
            WHERE tsb.group_id = ?
                """.trimIndent(),
                groupId,
            )
            appendOptional(" AND tsb.build_id = ?", buildId)
            append(" AND $sqlColumn IS NOT NULL AND $sqlColumn::text <> '' ")
            appendOptional(" AND $sqlColumn::text ILIKE ?", query, transform = { "%$it%" })
            append(" ORDER BY value ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }.mapNotNull { it["value"] as? String }
    }

    private suspend fun getTestSessionDistinctValuesCount(
        groupId: String,
        buildId: String?,
        column: TestSessionDistinctColumn,
        query: String? = null,
    ): Long = transaction {
        val sqlColumn = testSessionDistinctColumnSql(column)
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(DISTINCT $sqlColumn) AS total
            FROM metrics.test_session_builds tsb
            JOIN metrics.test_sessions_with_statistics tss
                ON tss.group_id = tsb.group_id
                AND tss.test_session_id = tsb.test_session_id
            WHERE tsb.group_id = ?
                """.trimIndent(),
                groupId,
            )
            appendOptional(" AND tsb.build_id = ?", buildId)
            append(" AND $sqlColumn IS NOT NULL AND $sqlColumn::text <> '' ")
            appendOptional(" AND $sqlColumn::text ILIKE ?", query, transform = { "%$it%" })
        }.firstOrNull()?.get("total").let(::totalAsLong)
    }

    private fun SqlBuilder.appendTestSessionFilters(
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String> = emptyList(),
    ) {
        appendOptional(" AND tss.test_task_id = ANY(?)", testTaskIds)
        appendOptional(" AND tss.created_by = ANY(?)", createdBys)
        appendOptional(" AND tss.result = ANY(?)", results)
        appendOptional(" AND tss.test_project_id = ANY(?)", testProjectIds)
    }

    private fun resolveTestSessionOrderBy(sortBy: String?, sortOrder: SortOrder?): String {
        val column = when (sortBy) {
            "sessionStartedAt" -> "tss.session_started_at"
            "successRate" -> "tss.success_rate"
            else -> "tss.session_started_at"
        }
        val direction = if (sortBy == null) {
            "DESC"
        } else {
            sqlSortDirection(sortOrder, default = SortOrder.DESC)
        }
        return "$column $direction NULLS LAST, tss.test_session_id ASC"
    }

    override suspend fun getMethodsWithCoverageByTestSession(
        buildId: String,
        testSessionId: String,
        testTags: List<String>,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        coverageAppEnvIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder)
        val orderBy = when (sortBy) {
            "probes_coverage_ratio" -> "probes_coverage_ratio $sortDirection, method_id ASC"
            "probes_count" -> "probes_count $sortDirection, method_id ASC"
            "covered_probes" -> "covered_probes $sortDirection, method_id ASC"
            else -> "signature ASC"
        }

        executeQueryReturnMap {
            append(
                """
                SELECT 
                    method_id,
                    signature,
                    class_name,
                    method_name,
                    method_params,
                    return_type,                    
                    probes_count,                    
                    covered_probes AS isolated_covered_probes,
                    covered_probes AS aggregated_covered_probes,                    
                    probes_coverage_ratio AS isolated_probes_coverage_ratio,
                    probes_coverage_ratio AS aggregated_probes_coverage_ratio                    
                FROM metrics.get_methods_with_coverage_by_test_session(
                    input_build_id => ?,
                    input_test_session_id => ?
                """.trimIndent(), buildId, testSessionId
            )
            appendOptional(", input_coverage_test_tags => ?", testTags)
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                ) 
                ORDER BY $orderBy
                """.trimIndent()
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getMethodsWithCoverageByTestSessionCount(
        buildId: String,
        testSessionId: String,
        testTags: List<String>,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        coverageAppEnvIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS cnt
            FROM metrics.get_methods_with_coverage_by_test_session(
                input_build_id => ?,
                input_test_session_id => ?
                """.trimIndent(), buildId, testSessionId
            )
            appendOptional(", input_coverage_test_tags => ?", testTags)
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(" ) ")
        }.firstOrNull()?.get("cnt")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getMethodsWithCoverageByTestDefinition(
        buildId: String,
        testSessionId: String,
        testDefinitionId: String,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        coverageAppEnvIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder)
        val orderBy = when (sortBy) {
            "probes_coverage_ratio" -> "probes_coverage_ratio $sortDirection, method_id ASC"
            "probes_count" -> "probes_count $sortDirection, method_id ASC"
            "covered_probes" -> "covered_probes $sortDirection, method_id ASC"
            else -> "signature ASC"
        }

        executeQueryReturnMap {
            append(
                """
                SELECT 
                    method_id,
                    signature,
                    class_name,
                    method_name,
                    method_params,
                    return_type,                    
                    probes_count,                    
                    covered_probes AS isolated_covered_probes,
                    covered_probes AS aggregated_covered_probes,                    
                    probes_coverage_ratio AS isolated_probes_coverage_ratio,
                    probes_coverage_ratio AS aggregated_probes_coverage_ratio                    
                FROM metrics.get_methods_with_coverage_by_test_definition(
                    input_build_id => ?,
                    input_test_session_id => ?,
                    input_test_definition_id => ?
                """.trimIndent(), buildId, testSessionId, testDefinitionId
            )
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                ) 
                ORDER BY $orderBy
                """.trimIndent()
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getMethodsWithCoverageByTestDefinitionCount(
        buildId: String,
        testSessionId: String,
        testDefinitionId: String,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        coverageAppEnvIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS cnt
            FROM metrics.get_methods_with_coverage_by_test_definition(
                input_build_id => ?,
                input_test_session_id => ?,
                input_test_definition_id => ?
                """.trimIndent(), buildId, testSessionId, testDefinitionId
            )
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(" ) ")
        }.firstOrNull()?.get("cnt")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getClassCoverageByTestSession(
        buildId: String,
        testSessionId: String,
        packageName: String?,
        testTags: List<String>,
        coverageAppEnvIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder)
        val orderBy = when (sortBy) {
            "methods_coverage_ratio" -> """
                CASE
                    WHEN methods_count > 0 THEN covered_methods::DOUBLE PRECISION / methods_count::DOUBLE PRECISION
                    ELSE 0
                END $sortDirection, class_name ASC
            """.trimIndent()

            "methods_count" -> "methods_count $sortDirection, class_name ASC"
            "covered_methods" -> "covered_methods $sortDirection, class_name ASC"
            "probes_coverage_ratio" -> """
                CASE
                    WHEN probes_count > 0 THEN covered_probes::DOUBLE PRECISION / probes_count::DOUBLE PRECISION
                    ELSE 0
                END $sortDirection, class_name ASC
            """.trimIndent()

            "probes_count" -> "probes_count $sortDirection, class_name ASC"
            "covered_probes" -> "covered_probes $sortDirection, class_name ASC"
            else -> "class_name ASC"
        }

        executeQueryReturnMap {
            append(
                """
                SELECT *
                FROM (
                    SELECT
                        class_name,
                        COUNT(*)::INT AS methods_count,
                        COUNT(*) FILTER (WHERE covered_probes > 0)::INT AS covered_methods,
                        COUNT(*) FILTER (WHERE covered_probes > 0)::INT AS aggregated_covered_methods,
                        (COUNT(*) - COUNT(*) FILTER (WHERE covered_probes > 0))::INT AS missed_methods,
                        COALESCE(SUM(probes_count), 0)::INT AS probes_count,
                        COALESCE(SUM(covered_probes), 0)::INT AS covered_probes,
                        COALESCE(SUM(covered_probes), 0)::INT AS aggregated_covered_probes,
                        (COALESCE(SUM(probes_count), 0) - COALESCE(SUM(covered_probes), 0))::INT AS missed_probes
                    FROM metrics.get_methods_with_coverage_by_test_session(
                        input_build_id => ?,
                        input_test_session_id => ?
                """.trimIndent(), buildId, testSessionId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_coverage_test_tags => ?", testTags)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                    )
                    GROUP BY class_name
                ) AS class_coverage
                """.trimIndent()
            )
            appendOptional(" WHERE substring(class_name from '^(.*)/') = ?", packageName)
            append(" ORDER BY $orderBy")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getClassCoverageByTestSessionCount(
        buildId: String,
        testSessionId: String,
        packageName: String?,
        testTags: List<String>,
        coverageAppEnvIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS cnt
                FROM (
                    SELECT class_name
                    FROM metrics.get_methods_with_coverage_by_test_session(
                        input_build_id => ?,
                        input_test_session_id => ?
                """.trimIndent(), buildId, testSessionId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_coverage_test_tags => ?", testTags)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                    )
                    GROUP BY class_name
                ) AS class_coverage
                """.trimIndent()
            )
            appendOptional(" WHERE substring(class_name from '^(.*)/') = ?", packageName)
        }.firstOrNull()?.get("cnt")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    override suspend fun getClassCoverageByTestDefinition(
        buildId: String,
        testSessionId: String,
        testDefinitionId: String,
        packageName: String?,
        coverageAppEnvIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder)
        val orderBy = when (sortBy) {
            "methods_coverage_ratio" -> """
                CASE
                    WHEN methods_count > 0 THEN covered_methods::DOUBLE PRECISION / methods_count::DOUBLE PRECISION
                    ELSE 0
                END $sortDirection, class_name ASC
            """.trimIndent()

            "methods_count" -> "methods_count $sortDirection, class_name ASC"
            "covered_methods" -> "covered_methods $sortDirection, class_name ASC"
            "probes_coverage_ratio" -> """
                CASE
                    WHEN probes_count > 0 THEN covered_probes::DOUBLE PRECISION / probes_count::DOUBLE PRECISION
                    ELSE 0
                END $sortDirection, class_name ASC
            """.trimIndent()

            "probes_count" -> "probes_count $sortDirection, class_name ASC"
            "covered_probes" -> "covered_probes $sortDirection, class_name ASC"
            else -> "class_name ASC"
        }

        executeQueryReturnMap {
            append(
                """
                SELECT *
                FROM (
                    SELECT
                        class_name,
                        COUNT(*)::INT AS methods_count,
                        COUNT(*) FILTER (WHERE covered_probes > 0)::INT AS covered_methods,
                        COUNT(*) FILTER (WHERE covered_probes > 0)::INT AS aggregated_covered_methods,
                        (COUNT(*) - COUNT(*) FILTER (WHERE covered_probes > 0))::INT AS missed_methods,
                        COALESCE(SUM(probes_count), 0)::INT AS probes_count,
                        COALESCE(SUM(covered_probes), 0)::INT AS covered_probes,
                        COALESCE(SUM(covered_probes), 0)::INT AS aggregated_covered_probes,
                        (COALESCE(SUM(probes_count), 0) - COALESCE(SUM(covered_probes), 0))::INT AS missed_probes
                    FROM metrics.get_methods_with_coverage_by_test_definition(
                        input_build_id => ?,
                        input_test_session_id => ?,
                        input_test_definition_id => ?
                """.trimIndent(), buildId, testSessionId, testDefinitionId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                    )
                    GROUP BY class_name
                ) AS class_coverage
                """.trimIndent()
            )
            appendOptional(" WHERE substring(class_name from '^(.*)/') = ?", packageName)
            append(" ORDER BY $orderBy")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getClassCoverageByTestDefinitionCount(
        buildId: String,
        testSessionId: String,
        testDefinitionId: String,
        packageName: String?,
        coverageAppEnvIds: List<String>,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS cnt
                FROM (
                    SELECT class_name
                    FROM metrics.get_methods_with_coverage_by_test_definition(
                        input_build_id => ?,
                        input_test_session_id => ?,
                        input_test_definition_id => ?
                """.trimIndent(), buildId, testSessionId, testDefinitionId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
            append(
                """
                    )
                    GROUP BY class_name
                ) AS class_coverage
                """.trimIndent()
            )
            appendOptional(" WHERE substring(class_name from '^(.*)/') = ?", packageName)
        }.firstOrNull()?.get("cnt")?.let {
            when (it) {
                is Long -> it
                is Number -> it.toLong()
                else -> 0L
            }
        } ?: 0L
    }

    private fun resolveImpactedTestsOrderBy(sortBy: String?, sortOrder: SortOrder?): String? {
        val column = when (sortBy) {
            "test_path" -> "test_path"
            "test_name" -> "test_name"
            "test_runner" -> "test_runner"
            "impacted_methods" -> "impacted_methods"
            else -> return null
        }
        return "$column ${sqlSortDirection(sortOrder)}"
    }

    override suspend fun getImpactedTests(
        targetBuildId: String,
        baselineBuildId: String,
        testTaskId: String?,
        testTags: List<String>,
        testPathPattern: String?,
        testNamePattern: String?,
        testRunner: String?,
        testProjectId: String?,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        excludeMethodSignatures: List<String>,
        coverageBranches: List<String>,
        coverageAppEnvIds: List<String>,
        testDefinitionId: String?,
        impactStatuses: List<TestImpactStatus>,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveImpactedTestsOrderBy(sortBy, sortOrder)

        executeQueryReturnMap {
            append(
                """
                SELECT
                    test_definition_id,
                    test_path,
                    test_name,
                    test_runner,
                    test_task_ids,
                    test_project_id,
                    test_tags,
                    test_metadata,
                    impact_status,
                    impacted_methods                 
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                    """.trimIndent(), targetBuildId, baselineBuildId
            )

            appendOptional(", input_test_task_id => ?", testTaskId)
            appendOptional(", input_test_tags => ?", testTags)
            appendOptional(", input_test_path_pattern => ?", testPathPattern) { "$it%" }
            appendOptional(", input_test_name_pattern => ?", testNamePattern) { "$it%" }
            appendOptional(", input_test_project_id => ?", testProjectId)

            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_method_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_exclude_method_signatures => ?", excludeMethodSignatures)

            appendOptional(", input_coverage_branches => ?", coverageBranches)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)

            appendOptional(", input_impact_statuses => ?", impactStatuses.map { it.name })

            append(
                """
                )
            """.trimIndent()
            )
            appendImpactedTestsResultFilters(testDefinitionId, testRunner)

            if (orderBy != null) {
                append(" ORDER BY $orderBy")
            }

            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getImpactedTestsCount(
        targetBuildId: String,
        baselineBuildId: String,

        testTaskId: String?,
        testTags: List<String>,
        testPathPattern: String?,
        testNamePattern: String?,
        testRunner: String?,
        testProjectId: String?,

        packageNamePattern: String?,
        methodSignaturePattern: String?,
        excludeMethodSignatures: List<String>,

        coverageBranches: List<String>,
        coverageAppEnvIds: List<String>,

        testDefinitionId: String?,
        impactStatuses: List<TestImpactStatus>,
    ): Long = transaction {
        val result = executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS cnt
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendOptional(", input_test_task_id => ?", testTaskId)
            appendOptional(", input_test_tags => ?", testTags)
            appendOptional(", input_test_path_pattern => ?", testPathPattern) { "$it%" }
            appendOptional(", input_test_name_pattern => ?", testNamePattern) { "$it%" }
            appendOptional(", input_test_project_id => ?", testProjectId)

            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_method_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_exclude_method_signatures => ?", excludeMethodSignatures)

            appendOptional(", input_coverage_branches => ?", coverageBranches)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)

            appendOptional(", input_impact_statuses => ?", impactStatuses.map { it.name })

            append(
                """
                )
            """.trimIndent()
            )
            appendImpactedTestsResultFilters(testDefinitionId, testRunner)
        }
        (result.firstOrNull()?.get("cnt") as? Number)?.toLong() ?: 0
    }

    override suspend fun getImpactedTestsFilterOptions(
        targetBuildId: String,
        baselineBuildId: String,
        packageNamePattern: String?,
        methodSignaturePattern: String?,
        excludeMethodSignatures: List<String>,
        coverageBranches: List<String>,
        coverageAppEnvIds: List<String>,
    ): Map<String, List<String>> = transaction {
        fun SqlBuilder.appendImpactedTestsFilterParams() {
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_method_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_exclude_method_signatures => ?", excludeMethodSignatures)
            appendOptional(", input_coverage_branches => ?", coverageBranches)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
        }

        val paths = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT test_path AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                )
                WHERE test_path IS NOT NULL AND test_path <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        val names = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT test_name AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                )
                WHERE test_name IS NOT NULL AND test_name <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        val runners = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT test_runner AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                )
                WHERE test_runner IS NOT NULL AND test_runner <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        val tags = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT tag AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                ) t
                CROSS JOIN LATERAL unnest(COALESCE(t.test_tags, ARRAY[]::varchar[])) AS tag
                WHERE tag IS NOT NULL AND tag <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        val testTaskIds = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT test_task_id AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                ) it
                CROSS JOIN LATERAL unnest(it.test_task_ids) AS test_task_id
                WHERE test_task_id IS NOT NULL AND test_task_id <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        val testProjectIds = executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT test_project_id AS value
                FROM metrics.get_impacted_tests_v3(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendImpactedTestsFilterParams()
            append(
                """
                )
                WHERE test_project_id IS NOT NULL AND test_project_id <> ''
                ORDER BY 1
                """.trimIndent()
            )
        }.mapNotNull { it["value"] as? String }

        mapOf(
            "testPaths" to paths,
            "testNames" to names,
            "testRunners" to runners,
            "testTags" to tags,
            "testTaskIds" to testTaskIds,
            "testProjectIds" to testProjectIds,
        )
    }

    override suspend fun getTestSessionDateRange(
        groupId: String,
        testSessionId: String
    ): Pair<Instant, Instant>? {
        return transaction {
            val result = executeQueryReturnMap(
                """
                SELECT 
                    session_started_at,
                    last_session_heartbeat_at
                FROM metrics.test_sessions
                WHERE group_id = ? AND test_session_id = ?
                """.trimIndent(), groupId, testSessionId
            )
            val firstStartedAt = result.firstOrNull()?.get("session_started_at") as? LocalDateTime
            val lastStoppedAt = result.firstOrNull()?.get("last_session_heartbeat_at") as? LocalDateTime
            if (firstStartedAt != null && lastStoppedAt != null) {
                Pair(
                    firstStartedAt.atZone(ZoneId.systemDefault()).toInstant(),
                    lastStoppedAt.atZone(ZoneId.systemDefault()).toInstant()
                )
            } else {
                null
            }
        }
    }

    override suspend fun deleteAllTestDataCreatedBefore(groupId: String, timestamp: Instant) = transaction {
        val timestamp = Timestamp.from(timestamp)
        executeUpdate("DELETE FROM metrics.test_launches WHERE created_at_day < ?", timestamp)
        executeUpdate(
            """
                DELETE FROM metrics.build_method_test_definition_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.test_sessions ts 
                    WHERE ts.created_at_day < ?
                        AND ts.group_id = c.group_id
                        AND ts.test_session_id = c.test_session_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.build_method_test_session_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.test_sessions ts 
                    WHERE ts.created_at_day < ?
                        AND ts.group_id = c.group_id
                        AND ts.test_session_id = c.test_session_id
                )   
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.test_session_builds tsb
                WHERE EXISTS (SELECT 1 
                    FROM metrics.test_sessions ts 
                    WHERE ts.created_at_day < ?
                        AND ts.group_id = tsb.group_id
                        AND ts.test_session_id = tsb.test_session_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate("DELETE FROM metrics.test_sessions WHERE created_at_day < ?", timestamp)
        executeUpdate(
            """
                DELETE FROM metrics.build_method_test_definition_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.test_definitions td 
                    WHERE td.updated_at_day < ?
                        AND td.group_id = c.group_id
                        AND td.test_definition_id = c.test_definition_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.test_to_code_mapping tcm
                WHERE EXISTS (SELECT 1 
                    FROM metrics.test_definitions td
                    WHERE td.updated_at_day < ?
                        AND td.group_id = tcm.group_id
                        AND td.test_definition_id = tcm.test_definition_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate("DELETE FROM metrics.test_definitions WHERE updated_at_day < ?", timestamp)
    }

    override suspend fun deleteAllTestDataByTestSessionId(
        groupId: String,
        testProjectId: String?,
        testSessionId: String
    ) = transaction {
        deleteBuildMethodTestDefinitionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = testSessionId
        )
        deleteBuildMethodTestSessionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = testSessionId
        )
        deleteBuildCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = testSessionId
        )
        deleteTestLaunches(groupId, testProjectId = testProjectId, testSessionId = testSessionId)
        deleteTestSessionBuilds(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = testSessionId
        )
        deleteTestSessions(groupId, testProjectId = testProjectId, testSessionId = testSessionId)
    }

    override suspend fun deleteAllTestDataByTestProjectId(
        groupId: String,
        testProjectId: String,
    ) = transaction {
        deleteBuildMethodTestDefinitionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = null
        )
        deleteBuildMethodTestSessionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = null
        )
        deleteBuildMethodCoverage(groupId, appId = null, buildId = null, testProjectId = testProjectId)
        deleteBuildCoverage(groupId, appId = null, buildId = null, testProjectId = testProjectId, testSessionId = null)
        deleteMethodCoverage(groupId, appId = null, testProjectId = testProjectId)
        deleteTestToCodeMapping(groupId, appId = null, testProjectId = testProjectId)
        deleteTestLaunches(groupId, testProjectId = testProjectId, testSessionId = null)
        deleteTestSessionBuilds(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = testProjectId,
            testSessionId = null
        )
        deleteTestSessions(groupId, testProjectId = testProjectId, testSessionId = null)
        deleteTestDefinitions(groupId, testProjectId = testProjectId)
    }
}

private fun SqlBuilder.appendImpactedTestsResultFilters(
    testDefinitionId: String?,
    testRunner: String?,
) {
    val filters = buildList {
        if (!testDefinitionId.isNullOrBlank()) {
            add("test_definition_id = ?" to testDefinitionId)
        }
        if (!testRunner.isNullOrBlank()) {
            add("test_runner = ?" to testRunner)
        }
    }
    if (filters.isEmpty()) {
        return
    }
    append(" WHERE ")
    filters.forEachIndexed { index, (condition, value) ->
        if (index > 0) {
            append(" AND ")
        }
        append(condition, value)
    }
}
