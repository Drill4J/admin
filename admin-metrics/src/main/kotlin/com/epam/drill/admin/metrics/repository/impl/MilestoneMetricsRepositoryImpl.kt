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
import com.epam.drill.admin.metrics.config.executeQueryReturnMap
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.MilestoneMetricsRepository
import com.epam.drill.admin.metrics.util.sqlSortDirection

class MilestoneMetricsRepositoryImpl : MilestoneMetricsRepository {

    override suspend fun getMilestoneOverallReport(
        groupId: String, trackId: String, milestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    cov.aggregated_probes_coverage_ratio,
                    cov.aggregated_methods_coverage_ratio,
                    cov.aggregated_tested_methods,
                    cov.aggregated_missed_methods,
                    cov.total_methods,
                    qg.overall_coverage_target_percentage          AS code_coverage_target_percentage,
                    qg.overall_methods_coverage_target_percentage  AS method_coverage_target_percentage,
                    qg.overall_passed_tests_target_percentage      AS tests_passed_target_percentage,
                    t.passed_count,
                    t.failed_count,
                    t.total_count
                FROM metrics.get_milestones_with_coverage(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?
                ) cov
                LEFT JOIN config.milestone_quality_gates qg
                    ON qg.group_id = ? AND qg.track_id = ? AND qg.milestone_id = ?
                CROSS JOIN (
                    SELECT
                        COUNT(*) FILTER (WHERE test_result = 'PASSED')::INT AS passed_count,
                        COUNT(*) FILTER (WHERE test_result = 'FAILED')::INT AS failed_count,
                        COUNT(*)::INT                                       AS total_count
                    FROM metrics.get_milestone_completed_tests(
                        input_group_id => ?,
                        input_release_track_id => ?,
                        input_milestone_id => ?
                    )
                ) t
                """.trimIndent(),
                groupId, trackId, milestoneId,
                groupId, trackId, milestoneId,
                groupId, trackId, milestoneId,
            )
        }.firstOrNull()
    }

    override suspend fun getMilestoneImpactReport(
        groupId: String, trackId: String, milestoneId: String, baselineMilestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    cov.aggregated_change_probes_coverage_ratio,
                    cov.aggregated_change_methods_coverage_ratio,
                    cov.aggregated_tested_change_methods,
                    cov.aggregated_missed_change_methods,
                    cov.total_change_methods,
                    qg.impact_coverage_target_percentage          AS change_coverage_target_percentage,
                    qg.impact_methods_coverage_target_percentage  AS change_methods_coverage_target_percentage,
                    qg.impact_passed_tests_target_percentage      AS impacted_tests_passed_target_percentage,
                    t.passed_count,
                    t.failed_count,
                    t.missed_count,
                    t.total_count
                FROM metrics.get_milestones_with_coverage(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?,
                    input_baseline_milestone_id => ?
                ) cov
                LEFT JOIN config.milestone_quality_gates qg
                    ON qg.group_id = ? AND qg.track_id = ? AND qg.milestone_id = ?
                CROSS JOIN (
                    SELECT
                        COUNT(*) FILTER (WHERE ct.test_result = 'PASSED')::INT AS passed_count,
                        COUNT(*) FILTER (WHERE ct.test_result = 'FAILED')::INT AS failed_count,
                        COUNT(*) FILTER (WHERE ct.test_result IS NULL)::INT    AS missed_count,
                        COUNT(*)::INT                                          AS total_count
                    FROM metrics.get_milestone_impacted_tests(
                        input_group_id => ?,
                        input_release_track_id => ?,
                        input_milestone_id => ?,
                        input_baseline_milestone_id => ?
                    ) it
                    LEFT JOIN metrics.get_milestone_completed_tests(
                        input_group_id => ?,
                        input_release_track_id => ?,
                        input_milestone_id => ?
                    ) ct ON ct.test_project_id = it.test_project_id AND ct.test_definition_id = it.test_definition_id
                ) t
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId,
                groupId, trackId, milestoneId,
                groupId, trackId, milestoneId, baselineMilestoneId,
                groupId, trackId, milestoneId,
            )
        }.firstOrNull()
    }

    override suspend fun getMilestoneApps(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = if (sortBy == null) {
            "ma.app_id ASC"
        } else {
            "ma.$sortBy ${sqlSortDirection(sortOrder)} NULLS LAST, ma.app_id ASC"
        }
        executeQueryReturnMap {
            append(
                """
                SELECT
                    ma.*,
                    qg.code_coverage_target_percentage,
                    qg.method_coverage_target_percentage,
                    qg.tests_passed_target_percentage,
                    qg.change_coverage_target_percentage,
                    qg.change_methods_coverage_target_percentage,
                    qg.impacted_tests_passed_target_percentage
                FROM metrics.get_milestone_apps(
                    input_group_id              => ?,
                    input_release_track_id      => ?,
                    input_milestone_id          => ?,
                    input_baseline_milestone_id => ?
                ) ma
                LEFT JOIN config.app_quality_gates qg ON qg.group_id = ? AND qg.app_id = ma.app_id
                ORDER BY $orderBy
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId, groupId,
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getMilestoneAppsCount(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS total
                FROM config.milestone_apps ma
                WHERE ma.group_id = ? AND ma.track_id = ? AND ma.milestone_id = ?
                """.trimIndent(),
                groupId, trackId, milestoneId,
            )
        }.firstOrNull()?.get("total")?.let { (it as? Number)?.toLong() } ?: 0L
    }

    override suspend fun getMilestoneTestProjects(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = if (sortBy == null) {
            "tp.test_project_id ASC"
        } else {
            "tp.$sortBy ${sqlSortDirection(sortOrder)} NULLS LAST, tp.test_project_id ASC"
        }
        executeQueryReturnMap {
            append(
                """
                SELECT tp.*
                FROM metrics.get_milestone_test_projects(
                    input_group_id              => ?,
                    input_release_track_id      => ?,
                    input_milestone_id          => ?,
                    input_baseline_milestone_id => ?
                ) tp
                ORDER BY $orderBy
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId,
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getMilestoneTestProjectsCount(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): Long = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS total
                FROM config.milestone_test_projects mtp
                WHERE mtp.group_id = ? AND mtp.track_id = ? AND mtp.milestone_id = ?
                """.trimIndent(),
                groupId, trackId, milestoneId,
            )
        }.firstOrNull()?.get("total")?.let { (it as? Number)?.toLong() } ?: 0L
    }

    override suspend fun getMilestoneCoverage(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    total_probes,
                    aggregated_covered_probes,
                    total_change_probes,
                    aggregated_covered_change_probes
                FROM metrics.get_milestones_with_coverage(
                    input_group_id              => ?,
                    input_release_track_id      => ?,
                    input_milestone_id          => ?,
                    input_baseline_milestone_id => ?
                )
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId,
            )
        }.firstOrNull()
    }

    override suspend fun getMilestoneTestTypesCoverage(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                WITH test_types AS (
                    SELECT
                        COALESCE(tp.test_type, 'other')          AS test_type,
                        ARRAY_AGG(mtp.test_project_id)::VARCHAR[] AS test_project_ids
                    FROM config.milestone_test_projects mtp
                    JOIN config.test_projects tp
                        ON tp.group_id = mtp.group_id AND tp.test_project_id = mtp.test_project_id
                    WHERE mtp.group_id = ? AND mtp.track_id = ? AND mtp.milestone_id = ?
                    GROUP BY 1
                )
                SELECT
                    tt.test_type,
                    cov.aggregated_covered_probes,
                    cov.aggregated_covered_change_probes
                FROM test_types tt
                CROSS JOIN LATERAL metrics.get_milestones_with_coverage(
                    input_group_id                 => ?,
                    input_release_track_id         => ?,
                    input_milestone_id             => ?,
                    input_baseline_milestone_id    => ?,
                    input_coverage_test_project_ids => tt.test_project_ids
                ) cov
                ORDER BY tt.test_type
                """.trimIndent(),
                groupId, trackId, milestoneId,
                groupId, trackId, milestoneId, baselineMilestoneId,
            )
        }
    }
}
