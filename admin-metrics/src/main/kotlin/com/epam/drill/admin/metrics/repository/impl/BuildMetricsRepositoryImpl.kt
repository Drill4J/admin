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
import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.BuildMetricsRepository
import com.epam.drill.admin.metrics.util.sqlSortDirection
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class BuildMetricsRepositoryImpl : BuildMetricsRepository {

    override suspend fun buildExists(
        buildId: String
    ): Boolean = transaction {
        executeQueryReturnMap(
            "SELECT true FROM metrics.builds WHERE build_id = ?",
            buildId
        ).isNotEmpty()
    }

    override suspend fun getBuildOverallReport(
        groupId: String,
        appId: String,
        buildId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append("""
                SELECT
                    cov.aggregated_probes_coverage_ratio,
                    cov.aggregated_methods_coverage_ratio,
                    cov.aggregated_tested_methods,
                    cov.aggregated_missed_methods,
                    cov.total_methods,
                    qg.code_coverage_target_percentage,
                    qg.method_coverage_target_percentage,
                    qg.tests_passed_target_percentage,
                    t.passed_count,
                    t.failed_count,
                    t.total_count
                FROM metrics.get_builds_with_coverage_v3(
                    input_build_ids => ARRAY[?::VARCHAR]
                ) cov
            """.trimIndent(), buildId)
            append("""
                LEFT JOIN config.app_quality_gates qg ON qg.group_id = ? AND qg.app_id = ?
            """.trimIndent(), groupId, appId)
            append(
                """          
                CROSS JOIN (
                    SELECT
                        COUNT(*) FILTER (WHERE latest.test_result = 'PASSED')::INT AS passed_count,
                        COUNT(*) FILTER (WHERE latest.test_result = 'FAILED')::INT AS failed_count,
                        COUNT(*)::INT                                              AS total_count
                    FROM metrics.get_completed_tests(
                        input_group_id => ?,
                        input_build_ids => ARRAY[?::VARCHAR]
                    ) latest
                ) t
                """.trimIndent(),
                groupId, buildId
            )
        }.firstOrNull()
    }

    override suspend fun getBuildImpactReport(
        groupId: String,
        appId: String,
        buildId: String,
        baselineBuildId: String,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append("""
                SELECT
                    cov.aggregated_change_probes_coverage_ratio,
                    cov.aggregated_change_methods_coverage_ratio,
                    cov.aggregated_tested_change_methods,
                    cov.aggregated_missed_change_methods,
                    cov.total_change_methods,
                    qg.change_coverage_target_percentage,
                    qg.change_methods_coverage_target_percentage,
                    qg.impacted_tests_passed_target_percentage,
                    t.passed_count,
                    t.failed_count,
                    t.missed_count,
                    t.total_count
                FROM metrics.get_builds_with_coverage_v3(
                    input_build_ids          => ARRAY[?::VARCHAR],
                    input_baseline_build_ids => ARRAY[?::VARCHAR]
                ) cov
            """.trimIndent(), buildId, baselineBuildId)
            append("""
                LEFT JOIN config.app_quality_gates qg ON qg.group_id = ? AND qg.app_id = ?        
            """.trimIndent(), groupId, appId)
            append(
                """                    
                CROSS JOIN (
                    SELECT
                        COUNT(*) FILTER (WHERE ct.test_result = 'PASSED')::INT AS passed_count,
                        COUNT(*) FILTER (WHERE ct.test_result = 'FAILED')::INT AS failed_count,
                        COUNT(*) FILTER (WHERE ct.test_result IS NULL)::INT    AS missed_count,
                        COUNT(*)::INT                                          AS total_count
                    FROM metrics.get_impacted_tests_v3(
                        input_build_id          => ?,
                        input_baseline_build_id => ?
                    ) it
                    LEFT JOIN metrics.get_completed_tests(
                        input_group_id => ?,
                        input_build_ids => ARRAY[?::VARCHAR]
                    ) ct 
                        ON ct.test_project_id = it.test_project_id 
                        AND ct.test_definition_id = it.test_definition_id
                ) t
                """.trimIndent(),
                buildId, baselineBuildId, groupId, buildId
            )
        }.firstOrNull()
    }

    override suspend fun getGroups(): List<String> = transaction {
        executeQueryReturnMap(
            """
            SELECT DISTINCT group_id
            FROM metrics.builds
            ORDER BY group_id
            """.trimIndent()
        ).map { it["group_id"] as String }
    }

    override suspend fun getApplications(groupId: String?): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT
                    group_id,
                    app_id
                FROM metrics.builds                
                """.trimIndent()
            )
            appendOptional(" WHERE builds.group_id = ?", groupId)
        }
    }

    override suspend fun getApplication(groupId: String, appId: String): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT DISTINCT
                    group_id,
                    app_id
                FROM metrics.builds
                """.trimIndent()
            )
            appendOptional(" WHERE builds.group_id = ? AND builds.app_id = ?", groupId, appId)
        }.firstOrNull()
    }

    override suspend fun getBuilds(
        groupId: String, appId: String,
        branches: List<String>, envIds: List<String>,
        commitSha: String?,
        buildVersion: String?,
        sortBy: BuildSortField?, sortOrder: SortOrder?,
        offset: Int?, limit: Int?
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT 
                b.build_id,
                b.group_id,
                b.app_id,
                b.version_id,
                b.app_env_ids,
                b.build_version,
                b.branch,
                b.commit_sha,                                
                b.commit_author,
                b.commit_message,
                b.committed_at,
                b.validation_status,
                b.agent_version,
                b.agent_env,
                b.agent_params,
                b.created_at
            FROM metrics.builds b
            WHERE b.group_id = ? AND b.app_id = ?
            """.trimIndent(), groupId, appId
            )
            appendOptional(" AND b.branch = ANY(?)", branches)
            appendOptional(" AND b.app_env_ids && ?::varchar[]", envIds)
            appendOptional(" AND b.commit_sha = ?", commitSha)
            appendOptional(" AND b.build_version = ?", buildVersion)
            val direction = sqlSortDirection(sortOrder, default = SortOrder.DESC)
            when (sortBy ?: BuildSortField.COMMIT_DATE) {
                BuildSortField.COMMIT_DATE -> "COALESCE(b.committed_at, b.created_at) $direction"
                BuildSortField.BUILD_VERSION -> (1..3).joinToString(separator = ", ") {
                    "SPLIT_PART(b.build_version, '.', $it) $direction"
                }
            }.let {
                append(" ORDER BY $it")
            }
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getAppBranches(
        groupId: String,
        appId: String,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<String> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT branch
            FROM metrics.builds
            WHERE group_id = ? AND app_id = ?
              AND branch IS NOT NULL AND branch <> ''
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND branch ILIKE ?", query, transform = { "%$it%" })
            append(" ORDER BY branch ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }.map { it["branch"] as String }
    }

    override suspend fun getAppBranchesCount(groupId: String, appId: String, query: String?): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(DISTINCT branch) AS total
            FROM metrics.builds
            WHERE group_id = ? AND app_id = ?
              AND branch IS NOT NULL AND branch <> ''
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND branch ILIKE ?", query, transform = { "%$it%" })
        }.firstOrNull()?.get("total").let(::totalAsLong)
    }

    override suspend fun getAppEnvIds(
        groupId: String,
        appId: String,
        query: String?,
        offset: Int?,
        limit: Int?,
    ): List<String> = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT DISTINCT env_id
            FROM metrics.builds b
            CROSS JOIN LATERAL unnest(b.app_env_ids) AS env_id
            WHERE b.group_id = ? AND b.app_id = ?
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND env_id ILIKE ?", query, transform = { "%$it%" })
            append(" ORDER BY env_id ")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }.map { it["env_id"] as String }
    }

    override suspend fun getAppEnvIdsCount(groupId: String, appId: String, query: String?): Long = transaction {
        executeQueryReturnMap {
            append(
                """
            SELECT COUNT(DISTINCT env_id) AS total
            FROM metrics.builds b
            CROSS JOIN LATERAL unnest(b.app_env_ids) AS env_id
            WHERE b.group_id = ? AND b.app_id = ?
                """.trimIndent(),
                groupId, appId
            )
            appendOptional(" AND env_id ILIKE ?", query, transform = { "%$it%" })
        }.firstOrNull()?.get("total").let(::totalAsLong)
    }

    override suspend fun getBuildDetail(buildId: String): Map<String, Any?>? = transaction {
        executeQueryReturnMap(
            """
            SELECT
                group_id,
                app_id,
                build_id,
                version_id,
                build_version,
                branch,
                commit_sha,
                commit_author,
                commit_message,
                committed_at,
                app_env_ids,
                total_classes,
                total_packages,
                deployment_count,
                total_methods,
                total_probes,
                validation_status,
                agent_version,
                agent_env,
                agent_params
            FROM metrics.builds
            WHERE build_id = ?
            """.trimIndent(),
            buildId
        ).firstOrNull()
    }

    override suspend fun getBuildCoverageSummary(
        buildId: String,
        baselineBuildId: String?,
        envIds: List<String>,
        branches: List<String>,
        testResults: List<String>,
        testProjectIds: List<String>,
    ): Map<String, Any?>? = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    total_probes,
                    isolated_covered_probes,
                    aggregated_covered_probes,
                    total_methods,
                    isolated_tested_methods,
                    aggregated_tested_methods,
                    total_change_probes,
                    aggregated_covered_change_probes
                FROM metrics.get_builds_with_coverage_v3(
                    input_build_ids => ARRAY[?]
                """.trimIndent(), buildId
            )
            appendOptional(", input_baseline_build_ids => ARRAY[?]", baselineBuildId)
            appendCoverageFilterParams(
                coverageAppEnvIds = envIds,
                coverageBranches = branches,
                coverageTestResults = testResults,
                coverageTestProjectIds = testProjectIds
            )
            append("\n)")
        }.firstOrNull()
    }

    override suspend fun getBuildTestTypesCoverage(
        buildId: String,
        baselineBuildId: String?,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                WITH test_types AS (
                    SELECT
                        COALESCE(tp.test_type, 'other')                   AS test_type,
                        ARRAY_AGG(DISTINCT ts.test_project_id)::VARCHAR[] AS test_project_ids
                    FROM metrics.test_session_builds tsb
                    JOIN metrics.test_sessions ts ON ts.group_id = tsb.group_id AND ts.test_session_id = tsb.test_session_id
                    LEFT JOIN config.test_projects tp ON tp.group_id = ts.group_id AND tp.test_project_id = ts.test_project_id
                    WHERE tsb.build_id = ?
                    GROUP BY 1
                )
                SELECT
                    tt.test_type,
                    cov.aggregated_covered_probes,
                    cov.aggregated_covered_change_probes
                FROM test_types tt
                CROSS JOIN LATERAL metrics.get_builds_with_coverage_v3(
                    input_build_ids => ARRAY[?]
                """.trimIndent(), buildId, buildId
            )
            appendOptional(", input_baseline_build_ids => ARRAY[?]", baselineBuildId)
            append(
                """
                    , input_coverage_test_project_ids => tt.test_project_ids
                ) cov
                ORDER BY tt.test_type
                """.trimIndent()
            )
        }
    }

    override suspend fun getAppCoverageTrends(
        groupId: String,
        appId: String,
        branches: List<String>,
        envIds: List<String>,
        testResults: List<String>,
        testProjectIds: List<String>,
        size: Int,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                WITH builds AS (
                    SELECT
                        b.group_id,
                        b.app_id,
                        b.build_id,
                        b.build_version AS build_label,
                        COALESCE(b.committed_at, b.created_at) AS build_date,
                        b.committed_at,
                        b.created_at
                    FROM metrics.builds b
                    WHERE b.group_id = ?
                      AND b.app_id = ?
                """.trimIndent(),
                groupId,
                appId,
            )
            appendOptional(" AND b.branch = ANY(?)", branches)
            appendOptional(" AND b.app_env_ids && ?::varchar[]", envIds)
            append(
                """
                    ORDER BY b.created_at DESC
                    LIMIT ?
                )
                SELECT
                    b.build_id,
                    b.build_label,
                    b.build_date,
                    COALESCE(c.isolated_probes_coverage_ratio, 0) AS isolated_probes_coverage_ratio,
                    COALESCE(c.aggregated_probes_coverage_ratio, 0) AS aggregated_probes_coverage_ratio
                FROM builds b
                LEFT JOIN metrics.get_builds_with_coverage_v3(
                    input_build_ids => ARRAY(SELECT build_id FROM builds)
                """.trimIndent(),
                size,
            )
            appendCoverageFilterParams(
                coverageAppEnvIds = envIds,
                coverageBranches = branches,
                coverageTestResults = testResults,
                coverageTestProjectIds = testProjectIds
            )
            append(
                """
                ) c
                    ON c.group_id = b.group_id
                    AND c.app_id = b.app_id
                    AND c.build_id = b.build_id
                ORDER BY b.build_date ASC, b.created_at ASC
                """.trimIndent()
            )
        }
    }

    override suspend fun getAppChangesTrends(
        groupId: String,
        appId: String,
        baselineBuildId: String,
        branches: List<String>,
        envIds: List<String>,
        testResults: List<String>,
        testProjectIds: List<String>,
        size: Int,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                WITH baseline_info AS (
                    SELECT COALESCE(b.committed_at, b.created_at) AS baseline_at
                    FROM metrics.builds b
                    WHERE b.build_id = ?
                ),
                builds AS (
                    SELECT
                        b.group_id,
                        b.app_id,
                        b.build_id,
                        b.build_version AS build_label,
                        COALESCE(b.committed_at, b.created_at) AS build_date,
                        b.committed_at,
                        b.created_at
                    FROM metrics.builds b
                    CROSS JOIN baseline_info bi
                    WHERE b.group_id = ?
                      AND b.app_id = ?
                      AND COALESCE(b.committed_at, b.created_at) >= bi.baseline_at
                """.trimIndent(),
                baselineBuildId,
                groupId,
                appId,
            )
            appendOptional(" AND b.branch = ANY(?)", branches)
            appendOptional(" AND b.app_env_ids && ?::varchar[]", envIds)
            append(
                """
                    ORDER BY COALESCE(b.committed_at, b.created_at) ASC, b.created_at ASC
                    LIMIT ?
                )
                SELECT
                    b.build_id,
                    b.build_label,
                    b.build_date,
                    COALESCE(c.total_change_probes, 0) AS total_probes,
                    COALESCE(c.isolated_covered_change_probes, 0) AS isolated_covered_probes,
                    COALESCE(c.aggregated_covered_change_probes, 0) AS aggregated_covered_probes,
                    COALESCE(c.total_change_methods, 0) AS total_methods,
                    COALESCE(c.isolated_tested_change_methods, 0) AS isolated_tested_methods,
                    COALESCE(c.aggregated_tested_change_methods, 0) AS aggregated_tested_methods
                FROM builds b
                LEFT JOIN metrics.get_builds_with_coverage_v3(
                    input_build_ids => ARRAY(SELECT build_id FROM builds),
                    input_baseline_build_ids => ARRAY[?]
                """.trimIndent(),
                size,
                baselineBuildId,
            )
            appendCoverageFilterParams(
                coverageAppEnvIds = envIds,
                coverageBranches = branches,
                coverageTestResults = testResults,
                coverageTestProjectIds = testProjectIds
            )
            append(
                """
                ) c
                    ON c.group_id = b.group_id
                    AND c.app_id = b.app_id
                    AND c.build_id = b.build_id
                ORDER BY b.build_date ASC, b.created_at ASC
                """.trimIndent()
            )
        }
    }

    override suspend fun getChangesSummary(
        buildId: String,
        baselineBuildId: String,
    ): Map<String, Any?> = transaction {
        executeQueryReturnMap(
            """
            SELECT
                COUNT(CASE WHEN change_type = 'modified' THEN 1 END) AS modified_methods,
                COUNT(CASE WHEN change_type = 'new' THEN 1 END) AS new_methods,
                COUNT(CASE WHEN change_type = 'deleted' THEN 1 END) AS deleted_methods
            FROM metrics.get_changes(
                input_build_id => ?,
                input_baseline_build_id => ?,
                include_deleted => true
            )
            """.trimIndent(),
            buildId,
            baselineBuildId
        ).firstOrNull() ?: mapOf(
            "modified_methods" to 0,
            "new_methods" to 0,
            "deleted_methods" to 0
        )
    }

    override suspend fun getSimilarBuilds(buildId: String): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap(
            """
            SELECT
                sb.build_id,
                b.version_id,
                b.build_version,
                b.branch,
                sb.identity_ratio,
                sb.target_equal_methods,
                sb.target_total_methods
            FROM metrics.get_similar_builds(input_build_id => ?) sb
            JOIN metrics.builds b
                ON b.group_id = sb.group_id
                AND b.app_id = sb.app_id
                AND b.build_id = sb.build_id
            ORDER BY sb.identity_ratio DESC, b.committed_at DESC NULLS LAST
            """.trimIndent(),
            buildId
        )
    }

    override suspend fun getBuildsCount(
        groupId: String, appId: String,
        branches: List<String>, envIds: List<String>,
        commitSha: String?,
        buildVersion: String?,
    ): Long = transaction {
        val result = executeQueryReturnMap {
            append(
                """
            SELECT COUNT(*) AS cnt
            FROM metrics.builds b
            WHERE b.group_id = ? AND b.app_id = ?
            """.trimIndent(), groupId, appId
            )
            appendOptional(" AND b.branch = ANY(?)", branches)
            appendOptional(" AND b.app_env_ids && ?::varchar[]", envIds)
            appendOptional(" AND b.commit_sha = ?", commitSha)
            appendOptional(" AND b.build_version = ?", buildVersion)
        }
        (result[0]["cnt"] as? Number)?.toLong() ?: 0
    }

    override suspend fun getMethodsWithCoverage(
        buildId: String,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
        packageName: String?,
        className: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?, limit: Int?
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder)
        val orderBy = when (sortBy) {
            "isolated_probes_coverage_ratio" ->
                "isolated_probes_coverage_ratio $sortDirection, method_id ASC"

            "probes_count" -> "probes_count $sortDirection, method_id ASC"
            "isolated_covered_probes" -> "isolated_covered_probes $sortDirection, method_id ASC"
            else -> "method_id ASC"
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
                    isolated_covered_probes,
                    aggregated_covered_probes,                    
                    isolated_probes_coverage_ratio,
                    aggregated_probes_coverage_ratio                    
                FROM metrics.get_methods_with_coverage(
                    input_build_id => ?
                """.trimIndent(), buildId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_class_name_pattern => ?", className) { "%$it" }
            appendCoverageFilterParams(
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds
            )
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

    override suspend fun getBuildChanges(
        buildId: String,
        baselineBuildId: String,
        groupId: String,
        appId: String,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
        changeTypes: List<String>,
        hasImpactedTests: Boolean?,
        methodSignature: String?,
        testDefinitionId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>> = transaction {
        val orderBy = resolveBuildChangeOrderBy(sortBy, sortOrder)
        executeQueryReturnMap {
            append(
                """
                SELECT
                    c.change_type,
                    c.class_name,
                    c.method_name,
                    c.method_params,
                    c.return_type,
                    c.probes_count,
                    c.isolated_covered_probes,
                    c.isolated_missed_probes,
                    c.isolated_probes_coverage_ratio,
                    c.aggregated_covered_probes,
                    c.aggregated_missed_probes,
                    c.aggregated_probes_coverage_ratio,
                    c.signature,
                    COALESCE(i.impacted_tests, 0) AS impacted_tests
                """.trimIndent()
            )
            appendBuildChangesFromClause(
                buildId = buildId,
                baselineBuildId = baselineBuildId,
                groupId = groupId,
                appId = appId,
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds,
                changeTypes = changeTypes,
                hasImpactedTests = hasImpactedTests,
                methodSignature = methodSignature,
                testDefinitionId = testDefinitionId,
            )
            append(" ORDER BY $orderBy")
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getBuildChangesCount(
        buildId: String,
        baselineBuildId: String,
        groupId: String,
        appId: String,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
        changeTypes: List<String>,
        hasImpactedTests: Boolean?,
        methodSignature: String?,
        testDefinitionId: String?,
    ): Long = transaction {
        val result = executeQueryReturnMap {
            append(" SELECT COUNT(*) AS cnt ")
            appendBuildChangesFromClause(
                buildId = buildId,
                baselineBuildId = baselineBuildId,
                groupId = groupId,
                appId = appId,
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds,
                changeTypes = changeTypes,
                hasImpactedTests = hasImpactedTests,
                methodSignature = methodSignature,
                testDefinitionId = testDefinitionId,
            )
        }
        (result.firstOrNull()?.get("cnt") as? Number)?.toLong() ?: 0
    }

    private fun SqlBuilder.appendBuildChangesFromClause(
        buildId: String,
        baselineBuildId: String,
        groupId: String,
        appId: String,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
        changeTypes: List<String>,
        hasImpactedTests: Boolean?,
        methodSignature: String?,
        testDefinitionId: String?,
    ) {
        append("\n")
        append(
            """
                FROM metrics.get_changes_with_coverage(
                    input_build_id => ?,
                    input_baseline_build_id => ?
            """.trimIndent(), buildId, baselineBuildId
        )
        appendCoverageFilterParams(
            coverageAppEnvIds = coverageAppEnvIds,
            coverageBranches = coverageBranches,
            coverageTestResults = coverageTestResults,
            coverageTestProjectIds = coverageTestProjectIds
        )
        val includeEqual = changeTypes.any { it.equals("equal", ignoreCase = true) }
        appendOptional(", include_deleted => ?", true) { it }
        appendOptional(", include_equal => ?", includeEqual) { it }
        append(
            """
                ) c
                LEFT JOIN metrics.get_impacted_methods_v2(
                    input_build_id => ?,
                    input_baseline_build_id => ?
            """.trimIndent(), buildId, baselineBuildId
        )
        append(
            """
                ) i ON c.signature = i.signature
                WHERE 1 = 1
            """.trimIndent()
        )
        appendOptional(" AND c.change_type = ANY(?)", changeTypes)
        if (hasImpactedTests == true) {
            append(" AND COALESCE(i.impacted_tests, 0) > 0")
        }
        appendOptional(" AND c.signature = ?", methodSignature)
        if (testDefinitionId != null) {
            append(
                """
                 AND EXISTS (
                    SELECT 1
                    FROM metrics.test_to_code_mapping tc
                    WHERE tc.group_id = ?
                        AND tc.app_id = ?
                        AND tc.signature = c.signature
                        AND tc.test_definition_id = ?
                )
                """.trimIndent(), groupId, appId, testDefinitionId
            )
        }
    }

    private fun resolveBuildChangeOrderBy(sortBy: String?, sortOrder: SortOrder?): String {
        val direction = sqlSortDirection(
            sortOrder,
            default = if (sortBy == null) SortOrder.DESC else SortOrder.ASC
        )
        val column = when (sortBy) {
            "changeType" -> "c.change_type"
            "coverageRatioInOtherBuilds" -> "c.aggregated_probes_coverage_ratio"
            "impactedTests" -> "impacted_tests"
            "signature" -> "c.signature"
            null, "aggregatedMissedProbes" -> "c.aggregated_missed_probes"
            else -> "c.aggregated_missed_probes"
        }
        return "$column $direction NULLS LAST, c.signature ASC"
    }

    override suspend fun getChangesWithCoverage(
        buildId: String,
        baselineBuildId: String?,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
        packageName: String?,
        className: String?,
        offset: Int?,
        limit: Int?,
        includeDeleted: Boolean?,
        includeEqual: Boolean?
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT 
                    signature,
                    class_name,
                    method_name,
                    method_params,
                    return_type,
                    change_type,
                    probes_count,                    
                    isolated_covered_probes,
                    aggregated_covered_probes,                    
                    isolated_probes_coverage_ratio,
                    aggregated_probes_coverage_ratio                    
                FROM metrics.get_changes_with_coverage(
                    input_build_id => ?
                """.trimIndent(), buildId
            )
            appendOptional(", input_baseline_build_id => ?", baselineBuildId)
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendOptional(", input_class_name_pattern => ?", className) { "%$it" }
            appendCoverageFilterParams(
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds
            )
            appendOptional(", include_deleted => ?", includeDeleted) { it }
            appendOptional(", include_equal => ?", includeEqual) { it }
            append(
                """
                ) 
                ORDER BY signature    
                """.trimIndent()
            )
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getPackageCoverage(
        buildId: String,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
    ): List<Map<String, Any?>> = transaction {
        executeQueryReturnMap {
            append(
                """
                SELECT
                    package_name,
                    COUNT(*)::INT AS methods_count,
                    COUNT(*) FILTER (WHERE isolated_covered_probes > 0)::INT AS covered_methods,
                    COUNT(*) FILTER (WHERE aggregated_covered_probes > 0)::INT AS aggregated_covered_methods,
                    (COUNT(*) - COUNT(*) FILTER (WHERE isolated_covered_probes > 0))::INT AS missed_methods,
                    COALESCE(SUM(probes_count), 0)::INT AS probes_count,
                    COALESCE(SUM(isolated_covered_probes), 0)::INT AS covered_probes,
                    COALESCE(SUM(aggregated_covered_probes), 0)::INT AS aggregated_covered_probes,
                    (COALESCE(SUM(probes_count), 0) - COALESCE(SUM(isolated_covered_probes), 0))::INT AS missed_probes
                FROM (
                    SELECT
                        $PACKAGE_NAME_SQL AS package_name,
                        probes_count,
                        isolated_covered_probes,
                        aggregated_covered_probes
                    FROM metrics.get_methods_with_coverage(
                        input_build_id => ?
                """.trimIndent(), buildId
            )
            appendCoverageFilterParams(
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds
            )
            append(
                """
                    )
                ) methods_with_package
                GROUP BY package_name
                ORDER BY package_name
                """.trimIndent()
            )
        }
    }

    override suspend fun getClassCoverage(
        buildId: String,
        packageName: String?,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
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
                        COUNT(*) FILTER (WHERE isolated_covered_probes > 0)::INT AS covered_methods,
                        COUNT(*) FILTER (WHERE aggregated_covered_probes > 0)::INT AS aggregated_covered_methods,
                        (COUNT(*) - COUNT(*) FILTER (WHERE isolated_covered_probes > 0))::INT AS missed_methods,
                        COALESCE(SUM(probes_count), 0)::INT AS probes_count,
                        COALESCE(SUM(isolated_covered_probes), 0)::INT AS covered_probes,
                        COALESCE(SUM(aggregated_covered_probes), 0)::INT AS aggregated_covered_probes,
                        (COALESCE(SUM(probes_count), 0) - COALESCE(SUM(isolated_covered_probes), 0))::INT AS missed_probes
                    FROM metrics.get_methods_with_coverage(
                        input_build_id => ?
                """.trimIndent(), buildId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendCoverageFilterParams(
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds
            )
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

    override suspend fun getClassCoverageCount(
        buildId: String,
        packageName: String?,
        coverageAppEnvIds: List<String>,
        coverageBranches: List<String>,
        coverageTestResults: List<String>,
        coverageTestProjectIds: List<String>,
    ): Long = transaction {
        val result = executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS cnt
                FROM (
                    SELECT class_name
                    FROM metrics.get_methods_with_coverage(
                        input_build_id => ?
                """.trimIndent(), buildId
            )
            appendOptional(", input_package_name_pattern => ?", packageName) { "$it%" }
            appendCoverageFilterParams(
                coverageAppEnvIds = coverageAppEnvIds,
                coverageBranches = coverageBranches,
                coverageTestResults = coverageTestResults,
                coverageTestProjectIds = coverageTestProjectIds
            )
            append(
                """
                    )
                    GROUP BY class_name
                ) AS class_coverage
                """.trimIndent()
            )
            // Match the direct-package restriction applied in getClassCoverage so the
            // total count stays consistent with the returned rows.
            appendOptional(" WHERE substring(class_name from '^(.*)/') = ?", packageName)
        }
        (result.firstOrNull()?.get("cnt") as? Number)?.toLong() ?: 0
    }

    override suspend fun getMethodsCount(
        buildId: String,
        packageNamePattern: String?,
        classNamePattern: String?
    ): Long = transaction {
        val result = executeQueryReturnMap {
            append(
                """
                SELECT COUNT(*) AS cnt
                FROM metrics.get_methods(
                    input_build_id => ?
            """.trimIndent(), buildId
            )
            appendOptional(", input_package_name_pattern => ?", packageNamePattern) { "$it%" }
            appendOptional(", input_class_name_pattern => ?", classNamePattern) { "%$it" }
            append(
                """
                )
            """.trimIndent()
            )
        }
        (result.firstOrNull()?.get("cnt") as? Number)?.toLong() ?: 0
    }

    override suspend fun getBuildDiffReport(
        buildId: String,
        baselineBuildId: String,
        coverageThreshold: Double,
    ): Map<String, Any?> = transaction {
        val result = executeQueryReturnMap {
            append(
                """
                    WITH 
                    Changes AS (
                        SELECT                             
                            COUNT(CASE WHEN change_type = 'modified' THEN 1 END) AS modified,                            
                            COUNT(CASE WHEN change_type = 'new' THEN 1 END) AS added,
                            COUNT(CASE WHEN change_type = 'deleted' THEN 1 END) AS deleted
                        FROM metrics.get_changes(
			                input_build_id => ?,
			                input_baseline_build_id => ?,
                            include_deleted => true
                        ) m   
                    ),
                    """.trimIndent(), buildId, baselineBuildId
            )
            append(
                """
                    TestedChanges AS (
                        SELECT
                            change_type,
                            COUNT(*) AS tested_methods                                                                                    
                        FROM metrics.get_changes_with_coverage(
                            input_build_id => ?,
                            input_baseline_build_id => ?,
                            input_coverage_test_results => array['PASSED']
                        )
                        WHERE aggregated_covered_probes > ?
                        GROUP BY change_type
                    ),
            """.trimIndent(), buildId, baselineBuildId, coverageThreshold
            )
            append(
                """
                    Coverage AS (
                        SELECT
                            isolated_probes_coverage_ratio,  
                            aggregated_probes_coverage_ratio,
                            isolated_change_probes_coverage_ratio,
                            aggregated_change_probes_coverage_ratio                            
                        FROM metrics.get_builds_with_coverage_v3(
                            input_build_ids => ARRAY[?],
                            input_baseline_build_ids => ARRAY[?]
                        )
                    ),
            """.trimIndent(), buildId, baselineBuildId
            )
            append(
                """
                    TestLaunches AS (
                        SELECT 
                            tl.test_definition_id,
                            MIN(tl.test_result) AS test_result
                        FROM metrics.test_launches tl
                        JOIN metrics.test_sessions ts ON ts.test_session_id = tl.test_session_id AND ts.group_id = tl.group_id
                        JOIN metrics.test_session_builds tsb ON tsb.test_session_id = ts.test_session_id AND tsb.group_id = ts.group_id
                        WHERE tsb.build_id = ?
                            AND tl.test_result IN ('PASSED', 'FAILED')	
                        GROUP BY tl.test_definition_id		
                    ),
            """.trimIndent(), buildId
            )
            append(
                """
                    ImpactedTests AS (
                        SELECT 
                            test_definition_id, 
                            group_id
                        FROM metrics.get_impacted_tests_v3(
                            input_build_id => ?,
                            input_baseline_build_id => ?
                        )
                    ),  
            """.trimIndent(), buildId, baselineBuildId
            )
            append(
                """
                    ImpactedTestsWithResults AS (
                        SELECT  
                            COUNT(*) AS impacted_tests,
		                    SUM(CASE WHEN test_result = 'PASSED' THEN 1 ELSE 0 END) AS passed_impacted_tests,
		                    SUM(CASE WHEN test_result = 'FAILED' THEN 1 ELSE 0 END) AS failed_impacted_tests
                        FROM ImpactedTests it	
                        LEFT JOIN TestLaunches tl ON tl.test_definition_id = it.test_definition_id	
                    ) 
            """.trimIndent()
            )
            append(
                """                    
                   SELECT 
                        (SELECT added FROM Changes) as changes_new_methods,
                        (SELECT modified FROM Changes) as changes_modified_methods,
                        (SELECT deleted FROM Changes) as changes_deleted_methods,
                        COALESCE((SELECT tested_methods FROM TestedChanges WHERE change_type = 'new'), 0) as tested_new_methods,
                        COALESCE((SELECT tested_methods FROM TestedChanges WHERE change_type = 'modified'), 0) as tested_modified_methods,
                        (SELECT isolated_probes_coverage_ratio FROM Coverage) as total_coverage,                                                                        
                        (SELECT aggregated_probes_coverage_ratio FROM Coverage) as total_aggregated_coverage,
                        (SELECT isolated_change_probes_coverage_ratio FROM Coverage) as coverage,                                                                        
                        (SELECT aggregated_change_probes_coverage_ratio FROM Coverage) as aggregated_coverage,
                        (SELECT impacted_tests FROM ImpactedTestsWithResults) AS impacted_tests,
                    	(SELECT passed_impacted_tests FROM ImpactedTestsWithResults) AS passed_impacted_tests,
                    	(SELECT failed_impacted_tests FROM ImpactedTestsWithResults) AS failed_impacted_tests
                """.trimIndent()
            )
        }
        result.firstOrNull() ?: emptyMap()
    }

    override suspend fun getImpactedMethods(
        targetBuildId: String,
        baselineBuildId: String,

        testTaskId: String?,
        testTags: List<String>,
        testPathPattern: String?,
        testNamePattern: String?,
        testProjectId: String?,

        packageNamePattern: String?,
        methodSignaturePattern: String?,
        excludeMethodSignatures: List<String>,

        coverageBranches: List<String>,
        coverageAppEnvIds: List<String>,

        sortBy: String?,
        sortOrder: SortOrder?,

        offset: Int?,
        limit: Int?
    ): List<Map<String, Any?>> = transaction {
        val sortDirection = sqlSortDirection(sortOrder, default = SortOrder.ASC)

        executeQueryReturnMap {
            append(
                """
                SELECT 
                    group_id,
                    app_id,
                    signature,
                    class_name,
                    method_name,
                    method_params,
                    return_type,
                    impacted_tests
                FROM metrics.get_impacted_methods_v2(
                    input_build_id => ?,
                    input_baseline_build_id => ?
                    """.trimIndent(), targetBuildId, baselineBuildId
            )
            appendOptional(", input_test_task_id => ?", testTaskId)
            appendOptional(", input_test_tags => ?", testTags)
            appendOptional(", input_test_path_pattern => ?", testPathPattern) { "$it%" }
            appendOptional(", input_test_name_pattern => ?", testNamePattern) { "$it%" }
            appendOptional(", input_test_project_id => ?", testProjectId)

            appendOptional(", input_package_name_pattern => ?", packageNamePattern)
            appendOptional(", input_method_signature_pattern => ?", methodSignaturePattern)
            appendOptional(", input_exclude_method_signatures => ?", excludeMethodSignatures)

            appendOptional(", input_coverage_branches => ?", coverageBranches)
            appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)

            append(
                """
                )
            """.trimIndent()
            )

            if (sortBy != null) {
                append(" ORDER BY $sortBy $sortDirection")
            }
            appendOptional(" OFFSET ?", offset)
            appendOptional(" LIMIT ?", limit)
        }
    }

    override suspend fun getInstanceDateRange(
        groupId: String,
        appId: String,
        buildId: String
    ): Pair<Instant, Instant>? {
        return transaction {
            val result = executeQueryReturnMap(
                """
                SELECT 
                    first_instance_created_at,
                    last_instance_heartbeat_at
                FROM metrics.builds
                WHERE group_id = ? AND app_id = ? AND build_id = ?
                """.trimIndent(), groupId, appId, buildId
            )
            val firstStartedAt = result.firstOrNull()?.get("first_instance_created_at") as? LocalDateTime
            val lastStoppedAt = result.firstOrNull()?.get("last_instance_heartbeat_at") as? LocalDateTime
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

    override suspend fun deleteAllBuildDataCreatedBefore(groupId: String, timestamp: Instant) = transaction {
        val timestamp = Timestamp.from(timestamp)
        executeUpdate(
            """
                DELETE FROM metrics.build_method_test_definition_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = c.group_id
                        AND b.app_id = c.app_id
                        AND b.build_id = c.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.build_method_test_session_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = c.group_id
                        AND b.app_id = c.app_id
                        AND b.build_id = c.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.build_method_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = c.group_id
                        AND b.app_id = c.app_id
                        AND b.build_id = c.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.build_coverage c
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = c.group_id
                        AND b.app_id = c.app_id
                        AND b.build_id = c.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.test_session_builds tsb
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = tsb.group_id
                        AND b.app_id = tsb.app_id
                        AND b.build_id = tsb.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.build_methods bm
                WHERE EXISTS (SELECT 1 
                    FROM metrics.builds b 
                    WHERE b.updated_at_day < ?
                        AND b.group_id = bm.group_id
                        AND b.app_id = bm.app_id
                        AND b.build_id = bm.build_id
                )
                """.trimIndent(), timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.methods m
                WHERE m.created_at_day < ?
                    AND NOT EXISTS (SELECT 1 
                        FROM metrics.build_methods bm 
                        WHERE bm.group_id = m.group_id 
                            AND bm.app_id = m.app_id
                            AND bm.method_id = m.method_id
                    )
                """.trimIndent(), timestamp
        )
        executeUpdate("DELETE FROM metrics.builds WHERE updated_at_day < ?", timestamp)
    }

    override suspend fun deleteAllDailyDataCreatedBefore(groupId: String, timestamp: Instant) = transaction {
        val timestamp = Timestamp.from(timestamp)
        executeUpdate("DELETE FROM metrics.method_daily_coverage WHERE created_at_day < ?", timestamp)
    }

    override suspend fun deleteAllAppDataByAppId(
        groupId: String,
        appId: String,
    ) = transaction {
        deleteBuildMethodTestDefinitionCoverage(
            groupId,
            appId = appId,
            buildId = null,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodTestSessionCoverage(
            groupId,
            appId = appId,
            buildId = null,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodCoverage(groupId, appId = appId, buildId = null, testProjectId = null)
        deleteBuildCoverage(groupId, appId = appId, buildId = null, testProjectId = null, testSessionId = null)
        deleteMethodCoverage(groupId, appId = appId, testProjectId = null)
        deleteTestToCodeMapping(groupId, appId = appId, testProjectId = null)
        deleteTestSessionBuilds(groupId, appId = appId, buildId = null, testProjectId = null, testSessionId = null)
        deleteBuildMethods(groupId, appId = appId, buildId = null)
        deleteBuilds(groupId, appId = appId, buildId = null)
        deleteMethods(groupId, appId = appId)
    }

    override suspend fun deleteAllBuildDataByBuildId(
        groupId: String,
        appId: String,
        buildId: String
    ) = transaction {
        deleteBuildMethodTestDefinitionCoverage(
            groupId,
            appId = appId,
            buildId = buildId,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodTestSessionCoverage(
            groupId,
            appId = appId,
            buildId = buildId,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodCoverage(groupId, appId = appId, buildId = buildId, testProjectId = null)
        deleteBuildCoverage(groupId, appId = appId, buildId = buildId, testProjectId = null, testSessionId = null)
        deleteTestSessionBuilds(groupId, appId = appId, buildId = buildId, testProjectId = null, testSessionId = null)
        deleteBuildMethods(groupId, appId = appId, buildId = buildId)
        deleteBuilds(groupId, appId = appId, buildId = buildId)
    }

    override suspend fun deleteAllGroupDataByGroupId(groupId: String) = transaction {
        deleteBuildMethodTestDefinitionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodTestSessionCoverage(
            groupId,
            appId = null,
            buildId = null,
            testProjectId = null,
            testSessionId = null
        )
        deleteBuildMethodCoverage(groupId, appId = null, buildId = null, testProjectId = null)
        deleteBuildCoverage(groupId, appId = null, buildId = null, testProjectId = null, testSessionId = null)
        deleteMethodCoverage(groupId, appId = null, testProjectId = null)
        deleteTestToCodeMapping(groupId, appId = null, testProjectId = null)
        deleteTestLaunches(groupId, testProjectId = null, testSessionId = null)
        deleteTestSessionBuilds(groupId, appId = null, buildId = null, testProjectId = null, testSessionId = null)
        deleteTestSessions(groupId, testProjectId = null, testSessionId = null)
        deleteTestDefinitions(groupId, testProjectId = null)
        deleteBuildMethods(groupId, appId = null, buildId = null)
        deleteBuilds(groupId, appId = null, buildId = null)
        deleteMethods(groupId, appId = null)
    }

    override suspend fun deleteAllOrphanReferences(groupId: String, timestamp: Instant) = transaction {
        val timestamp = Timestamp.from(timestamp)
        executeUpdate(
            """
                DELETE FROM metrics.methods m
                WHERE m.group_id = ?
                    AND m.created_at_day < ?
                    AND NOT EXISTS (SELECT 1 
                    FROM metrics.build_methods bm 
                    WHERE bm.group_id = m.group_id 
                        AND bm.app_id = m.app_id
                        AND bm.method_id = m.method_id
                )
                """.trimIndent(),
            groupId, timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.method_daily_coverage c
                WHERE c.group_id = ?
                    AND c.created_at_day < ?
                    AND NOT EXISTS (SELECT 1
                    FROM metrics.methods m
                    WHERE m.group_id = c.group_id
                        AND m.app_id = c.app_id
                        AND m.method_id = c.method_id
                )
                """.trimIndent(),
            groupId, timestamp
        )
        executeUpdate(
            """
                DELETE FROM metrics.test_to_code_mapping tcm
                WHERE tcm.group_id = ?
                    AND tcm.created_at_day < ?
                    AND NOT EXISTS (SELECT 1
                    FROM metrics.methods m
                    WHERE m.group_id = tcm.group_id
                        AND m.app_id = tcm.app_id
                        AND m.signature = tcm.signature
                )
                """.trimIndent(),
            groupId, timestamp
        )
    }
}

private fun SqlBuilder.appendCoverageFilterParams(
    coverageTestTags: List<String> = emptyList(),
    coverageAppEnvIds: List<String> = emptyList(),
    coverageBranches: List<String> = emptyList(),
    coverageTestResults: List<String> = emptyList(),
    coverageTestProjectIds: List<String> = emptyList(),
) {
    appendOptional(", input_coverage_test_tags => ?", coverageTestTags)
    appendOptional(", input_coverage_app_env_ids => ?", coverageAppEnvIds)
    appendOptional(", input_coverage_branches => ?", coverageBranches)
    appendOptional(", input_coverage_test_results => ?", coverageTestResults)
    appendOptional(", input_coverage_test_project_ids => ?", coverageTestProjectIds)
}

// Drill stores class names with "/" package separators (same as treemap builder).
private const val PACKAGE_NAME_SQL = """
    CASE
        WHEN POSITION('/' IN class_name) > 0 THEN
            REVERSE(SUBSTRING(REVERSE(class_name) FROM POSITION('/' IN REVERSE(class_name)) + 1))
        ELSE ''
    END
"""
