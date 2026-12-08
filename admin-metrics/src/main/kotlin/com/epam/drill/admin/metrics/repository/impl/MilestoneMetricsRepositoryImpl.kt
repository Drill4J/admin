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

    override suspend fun getMilestoneCoverageData(
        groupId: String, trackId: String, milestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    aggregated_probes_coverage_ratio,
                    aggregated_methods_coverage_ratio,
                    aggregated_tested_methods,
                    aggregated_missed_methods,
                    total_methods
                FROM metrics.get_milestones_with_coverage(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?
                )
                """.trimIndent(),
                groupId, trackId, milestoneId
            )
        }.firstOrNull()
    }

    override suspend fun getMilestoneTestCounts(
        groupId: String, trackId: String, milestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT 
                    COUNT(*) FILTER (WHERE test_result = 'PASSED')::INT AS passed_count,
                    COUNT(*) FILTER (WHERE test_result = 'FAILED')::INT AS failed_count,
                    COUNT(*)::INT                                       AS total_count
                FROM metrics.get_milestone_completed_tests(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?
                )
                """.trimIndent(),
                groupId, trackId, milestoneId
            )
        }.firstOrNull()
            ?.takeIf { row -> (row["total_count"] as? Number)?.toInt()?.let { n -> n > 0 } == true }
    }

    override suspend fun getMilestoneChangeCoverageData(
        groupId: String, trackId: String, milestoneId: String, baselineMilestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    aggregated_change_probes_coverage_ratio,
                    aggregated_change_methods_coverage_ratio,
                    aggregated_tested_change_methods,
                    aggregated_missed_change_methods,
                    total_change_methods
                FROM metrics.get_milestones_with_coverage(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?,
                    input_baseline_milestone_id => ?
                )
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId
            )
        }.firstOrNull()
    }

    override suspend fun getMilestoneImpactedTestCounts(
        groupId: String, trackId: String, milestoneId: String, baselineMilestoneId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT 
                    COUNT(*) FILTER (WHERE ct.test_result = 'PASSED')::INT AS passed_count,
                    COUNT(*) FILTER (WHERE ct.test_result = 'FAILED')::INT AS failed_count,
                    COUNT(*) FILTER (WHERE ct.test_result IS NULL)::INT    AS missed_count,
                    COUNT(*)::INT                                          AS total_count
                """
            )
            append(
                """
                FROM metrics.get_milestone_impacted_tests(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?,
                    input_baseline_milestone_id => ?
                ) it
                """,
                groupId, trackId, milestoneId, baselineMilestoneId
            )
            append(
                """
                LEFT JOIN metrics.get_milestone_completed_tests(
                    input_group_id => ?,
                    input_release_track_id => ?,
                    input_milestone_id => ?
                ) ct ON ct.test_project_id = it.test_project_id AND ct.test_definition_id = it.test_definition_id 
                """.trimIndent(),
                groupId, trackId, milestoneId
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
                SELECT ma.*
                FROM metrics.get_milestone_apps(
                    input_group_id              => ?,
                    input_release_track_id      => ?,
                    input_milestone_id          => ?,
                    input_baseline_milestone_id => ?
                ) ma
                ORDER BY $orderBy
                """.trimIndent(),
                groupId, trackId, milestoneId, baselineMilestoneId,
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
}
