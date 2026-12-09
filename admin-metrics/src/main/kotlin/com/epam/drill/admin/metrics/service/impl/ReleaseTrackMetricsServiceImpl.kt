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
package com.epam.drill.admin.metrics.service.impl

import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.repository.MilestoneRepository
import com.epam.drill.admin.metrics.config.MetricsConfig
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.MilestoneMetricsRepository
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.views.*

class ReleaseTrackMetricsServiceImpl(
    private val milestoneMetricsRepository: MilestoneMetricsRepository,
    private val milestoneRepository: MilestoneRepository,
    private val metricsConfig: MetricsConfig,
) : ReleaseTrackMetricsService {

    override suspend fun getMilestoneOverallReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): MilestoneReportView {
        val report = milestoneMetricsRepository.getMilestoneOverallReport(groupId, trackId, milestoneId)
            ?: return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = null,
                status = QualityGateStatus.CALCULATING
            )
        val targets = report.overallTargets()

        return milestoneReport(
            milestoneId = milestoneId,
            baselineMilestoneId = null,
            hasAnyTarget = targets.codeCoverageTargetPercentage != null ||
                    targets.methodsCoverageTargetPercentage != null ||
                    targets.passedTestsTargetPercentage != null,
            code = overallCodeCoverage(report, targets.codeCoverageTargetPercentage),
            methods = overallMethodCoverage(report, targets.methodsCoverageTargetPercentage),
            tests = overallTestsResult(report, targets.passedTestsTargetPercentage),
        )
    }

    override suspend fun getMilestoneImpactReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): MilestoneReportView {
        val baselineId = resolveBaseline(groupId, trackId, milestoneId, baselineMilestoneId)
            ?: return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = null,
                status = QualityGateStatus.SELECT_BASELINE
            )

        val report = milestoneMetricsRepository.getMilestoneImpactReport(groupId, trackId, milestoneId, baselineId)
            ?: return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = baselineId,
                status = QualityGateStatus.CALCULATING
            )
        val targets = report.impactTargets()

        return milestoneReport(
            milestoneId = milestoneId,
            baselineMilestoneId = baselineId,
            hasAnyTarget = targets.changeCodeCoverageTargetPercentage != null ||
                    targets.changeMethodsCoverageTargetPercentage != null ||
                    targets.impactedPassedTestsTargetPercentage != null,
            code = impactCodeCoverage(report, targets.changeCodeCoverageTargetPercentage),
            methods = impactMethodCoverage(report, targets.changeMethodsCoverageTargetPercentage),
            tests = impactTestsResult(report, targets.impactedPassedTestsTargetPercentage),
        )
    }

    override suspend fun getMilestoneApps(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<MilestoneAppView> {
        val validatedSortBy = validateSortBy(sortBy, MILESTONE_APPS_SORT_FIELDS)
        val baselineId = resolveBaseline(groupId, trackId, milestoneId, baselineMilestoneId)

        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            val rows = milestoneMetricsRepository.getMilestoneApps(
                groupId = groupId,
                trackId = trackId,
                milestoneId = milestoneId,
                baselineMilestoneId = baselineId,
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            )
            rows.map { row -> milestoneAppView(row, row.overallTargets(), row.impactTargets()) }
        } withTotal {
            milestoneMetricsRepository.getMilestoneAppsCount(groupId, trackId, milestoneId)
        }
    }

    override suspend fun getMilestoneTestProjects(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<MilestoneTestProjectView> {
        val validatedSortBy = validateSortBy(sortBy, MILESTONE_TEST_PROJECTS_SORT_FIELDS)
        val baselineId = resolveBaseline(groupId, trackId, milestoneId, baselineMilestoneId)

        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            val rows = milestoneMetricsRepository.getMilestoneTestProjects(
                groupId = groupId,
                trackId = trackId,
                milestoneId = milestoneId,
                baselineMilestoneId = baselineId,
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            )
            rows.map { row -> milestoneTestProjectView(row, hasBaseline = baselineId != null) }
        } withTotal {
            milestoneMetricsRepository.getMilestoneTestProjectsCount(groupId, trackId, milestoneId)
        }
    }

    override suspend fun getMilestoneAppsOverallChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): List<AppSizeOverallChartView> {
        return milestoneMetricsRepository.getMilestoneApps(
            groupId = groupId,
            trackId = trackId,
            milestoneId = milestoneId,
            baselineMilestoneId = null,
            sortBy = null,
            sortOrder = null,
            offset = null,
            limit = null,
        ).map { row ->
            AppSizeOverallChartView(
                appId = row["app_id"] as String,
                coverage = coverageProbes(row),
            )
        }
    }

    override suspend fun getMilestoneAppsImpactChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): List<AppSizeImpactChartView> {
        val baselineId = resolveBaseline(groupId, trackId, milestoneId, baselineMilestoneId)
            ?: return emptyList()

        return milestoneMetricsRepository.getMilestoneApps(
            groupId = groupId,
            trackId = trackId,
            milestoneId = milestoneId,
            baselineMilestoneId = baselineId,
            sortBy = null,
            sortOrder = null,
            offset = null,
            limit = null,
        ).filter { row -> row["baseline_build_id"] != null }
            .map { row ->
                AppSizeImpactChartView(
                    appId = row["app_id"] as String,
                    changeCoverage = changeCoverage(row),
                )
            }
    }

    override suspend fun getMilestoneTestTypesOverallChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): TestTypesChartView {
        val coverage = milestoneMetricsRepository.getMilestoneCoverage(groupId, trackId, milestoneId, null)
        val rows = milestoneMetricsRepository.getMilestoneTestTypesCoverage(groupId, trackId, milestoneId, null)

        return testTypesChartView(
            totalProbes = coverage?.intValue("total_probes") ?: 0,
            coveredProbes = coverage?.intValue("aggregated_covered_probes") ?: 0,
            rows = rows,
            coveredColumn = "aggregated_covered_probes",
        )
    }

    override suspend fun getMilestoneTestTypesImpactChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): TestTypesChartView {
        val baselineId = resolveBaseline(groupId, trackId, milestoneId, baselineMilestoneId)
            ?: return TestTypesChartView(
                probesCovered = 0,
                probesTotal = 0,
                valuePercentage = null,
                byTestType = emptyList(),
            )

        val coverage = milestoneMetricsRepository.getMilestoneCoverage(groupId, trackId, milestoneId, baselineId)
        val rows = milestoneMetricsRepository.getMilestoneTestTypesCoverage(groupId, trackId, milestoneId, baselineId)

        return testTypesChartView(
            totalProbes = coverage?.intValue("total_change_probes") ?: 0,
            coveredProbes = coverage?.intValue("aggregated_covered_change_probes") ?: 0,
            rows = rows,
            coveredColumn = "aggregated_covered_change_probes",
        )
    }

    /**
     * Returns the explicit baseline when it is a different, existing milestone of the track,
     * otherwise the previous milestone of the track (null for the first one).
     */
    private suspend fun resolveBaseline(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): String? {
        if (baselineMilestoneId == null) {
            return milestoneRepository.getPreviousMilestoneId(groupId, trackId, milestoneId)
        }
        require(baselineMilestoneId != milestoneId) {
            "Baseline milestone must differ from milestone $milestoneId"
        }
        require(milestoneRepository.exists(groupId, trackId, baselineMilestoneId)) {
            "Baseline milestone $baselineMilestoneId not found in release track $trackId"
        }
        return baselineMilestoneId
    }

    private fun milestoneReport(
        milestoneId: String,
        baselineMilestoneId: String?,
        hasAnyTarget: Boolean,
        code: QualityGateCodeCoverageResult,
        methods: QualityGateMethodCoverageResult,
        tests: QualityGateTestsResult?,
    ) = MilestoneReportView(
        milestoneId = milestoneId,
        baselineMilestoneId = baselineMilestoneId,
        status = gateStatus(hasAnyTarget, code, methods, tests),
        codeCoveragePercentage = code,
        methodsCoverage = methods,
        passedTests = tests,
    )

    private fun validateSortBy(sortBy: String?, allowedFields: Map<String, String>): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        allowedFields[normalized]
            ?: throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${allowedFields.keys.joinToString(", ")}"
            )
    }

    private fun milestoneTestProjectView(
        row: Map<String, Any?>,
        hasBaseline: Boolean,
    ): MilestoneTestProjectView = MilestoneTestProjectView(
        testProjectId = row["test_project_id"] as String,
        testType = row["test_type"] as String,
        affectedAppCount = row.intValue("affected_app_count"),
        overall = TestProjectSummaryView(
            totalTests = row.intValue("total_tests"),
            passedTests = row.intValue("passed_tests"),
            failedTests = row.intValue("failed_tests"),
        ),
        impact = if (hasBaseline) {
            TestProjectSummaryView(
                totalTests = row.intValue("impacted_tests"),
                passedTests = row.intValue("impacted_passed_tests"),
                failedTests = row.intValue("impacted_failed_tests"),
                missedTests = row.intValue("impacted_missed_tests"),
            )
        } else {
            null
        },
    )

    private fun milestoneAppView(
        row: Map<String, Any?>,
        overallTargets: OverallQualityGateTargets?,
        impactTargets: ImpactQualityGateTargets?,
    ): MilestoneAppView {
        val baselineBuildId = row["baseline_build_id"] as? String
        return MilestoneAppView(
            appId = row["app_id"] as String,
            buildId = row["build_id"] as String,
            baselineBuildId = baselineBuildId,
            coverage = coverageProbes(row),
            changeCoverage = baselineBuildId?.let { changeCoverage(row) },
            overall = overallGate(row, overallTargets),
            impact = baselineBuildId?.let { impactGate(row, impactTargets) },
        )
    }

    companion object {
        private val MILESTONE_APPS_SORT_FIELDS = mapOf(
            "codeCoveragePercentage" to "aggregated_probes_coverage_ratio",
            "methodsCoveragePercentage" to "aggregated_methods_coverage_ratio",
            "testsPassed" to "passed_tests",
            "changeCoveragePercentage" to "aggregated_change_probes_coverage_ratio",
            "changeMethodsCoveragePercentage" to "aggregated_change_methods_coverage_ratio",
            "impactedTests" to "impacted_tests",
        )

        private val MILESTONE_TEST_PROJECTS_SORT_FIELDS = mapOf(
            "testProjectId" to "test_project_id",
            "testType" to "test_type",
            "affectedAppCount" to "affected_app_count",
            "totalTests" to "total_tests",
            "passedTests" to "passed_tests",
            "failedTests" to "failed_tests",
            "impactedTests" to "impacted_tests",
        )
    }
}
