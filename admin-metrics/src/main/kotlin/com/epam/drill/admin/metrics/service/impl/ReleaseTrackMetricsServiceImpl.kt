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

import com.epam.drill.admin.config.ConfigDatabaseConfig
import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.repository.AppQualityGateRepository
import com.epam.drill.admin.config.repository.MilestoneRepository
import com.epam.drill.admin.config.repository.MilestoneQualityGateRepository
import com.epam.drill.admin.metrics.config.MetricsConfig
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.MilestoneMetricsRepository
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.views.*

class ReleaseTrackMetricsServiceImpl(
    private val milestoneMetricsRepository: MilestoneMetricsRepository,
    private val milestoneQualityGateRepository: MilestoneQualityGateRepository,
    private val appQualityGateRepository: AppQualityGateRepository,
    private val milestoneRepository: MilestoneRepository,
    private val metricsConfig: MetricsConfig,
) : ReleaseTrackMetricsService {

    override suspend fun getMilestoneOverallReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): MilestoneReportView {
        val coverageData = milestoneMetricsRepository.getMilestoneCoverageData(groupId, trackId, milestoneId)
        val targets = milestoneQualityGateRepository.getOverallTargets(groupId, trackId, milestoneId)
        val testsData = milestoneMetricsRepository.getMilestoneTestCounts(groupId, trackId, milestoneId)

        if (coverageData == null) {
            return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = null,
                status = QualityGateStatus.CALCULATING
            )
        }

        return milestoneReport(
            milestoneId = milestoneId,
            baselineMilestoneId = null,
            hasAnyTarget = targets != null && (targets.codeCoverageTargetPercentage != null ||
                    targets.methodsCoverageTargetPercentage != null ||
                    targets.passedTestsTargetPercentage != null),
            code = overallCodeCoverage(coverageData, targets?.codeCoverageTargetPercentage),
            methods = overallMethodCoverage(coverageData, targets?.methodsCoverageTargetPercentage),
            tests = testsData?.let { overallTestsResult(it, targets?.passedTestsTargetPercentage) },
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

        val coverageData = milestoneMetricsRepository.getMilestoneChangeCoverageData(groupId, trackId, milestoneId, baselineId)
            ?: return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = baselineId,
                status = QualityGateStatus.CALCULATING
            )
        val targets = milestoneQualityGateRepository.getImpactTargets(groupId, trackId, milestoneId)
        val testsData = milestoneMetricsRepository.getMilestoneImpactedTestCounts(groupId, trackId, milestoneId, baselineId)

        return milestoneReport(
            milestoneId = milestoneId,
            baselineMilestoneId = baselineId,
            hasAnyTarget = targets != null && (targets.changeCodeCoverageTargetPercentage != null ||
                    targets.changeMethodsCoverageTargetPercentage != null ||
                    targets.impactedPassedTestsTargetPercentage != null),
            code = impactCodeCoverage(coverageData, targets?.changeCodeCoverageTargetPercentage),
            methods = impactMethodCoverage(coverageData, targets?.changeMethodsCoverageTargetPercentage),
            tests = testsData?.let { impactTestsResult(it, targets?.impactedPassedTestsTargetPercentage) },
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
        val validatedSortBy = validateMilestoneAppsSortBy(sortBy)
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
            rows.map { row ->
                val appId = row["app_id"] as String
                val (overall, impact) = ConfigDatabaseConfig.transaction {
                    appQualityGateRepository.getOverall(groupId, appId) to
                            appQualityGateRepository.getImpact(groupId, appId)
                }
                milestoneAppView(row, overall, impact)
            }
        } withTotal {
            milestoneMetricsRepository.getMilestoneAppsCount(groupId, trackId, milestoneId)
        }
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

    private fun codeCoverageResult(ratio: Any?, target: Double?): QualityGateCodeCoverageResult {
        val pct = (ratio as? Double)?.times(100)
        return QualityGateCodeCoverageResult(
            valuePercentage = pct,
            targetPercentage = target,
            isPassed = if (pct != null && target != null) pct >= target else null,
        )
    }

    private fun methodCoverageResult(
        ratio: Any?,
        target: Double?,
        coveredCount: Any?,
        missedCount: Any?,
        totalCount: Any?,
    ): QualityGateMethodCoverageResult {
        val pct = (ratio as? Double)?.times(100)
        return QualityGateMethodCoverageResult(
            valuePercentage = pct,
            targetPercentage = target,
            isPassed = if (pct != null && target != null) pct >= target else null,
            coveredCount = (coveredCount as? Number)?.toInt(),
            totalCount = (totalCount as? Number)?.toInt(),
            missedCount = (missedCount as? Number)?.toInt(),
        )
    }

    private fun overallCodeCoverage(row: Map<String, Any?>, target: Double?) = codeCoverageResult(
        ratio = row["aggregated_probes_coverage_ratio"],
        target = target,
    )

    private fun overallMethodCoverage(row: Map<String, Any?>, target: Double?) = methodCoverageResult(
        ratio = row["aggregated_methods_coverage_ratio"],
        target = target,
        coveredCount = row["aggregated_tested_methods"],
        missedCount = row["aggregated_missed_methods"],
        totalCount = row["total_methods"],
    )

    private fun impactCodeCoverage(row: Map<String, Any?>, target: Double?) = codeCoverageResult(
        ratio = row["aggregated_change_probes_coverage_ratio"],
        target = target,
    )

    private fun impactMethodCoverage(row: Map<String, Any?>, target: Double?): QualityGateMethodCoverageResult {
        val total = (row["total_change_methods"] as? Number)?.toInt()
        val tested = (row["aggregated_tested_change_methods"] as? Number)?.toInt()
        return methodCoverageResult(
            ratio = row["aggregated_change_methods_coverage_ratio"],
            target = target,
            coveredCount = tested,
            missedCount = row["aggregated_missed_change_methods"]
                ?: if (total != null && tested != null) total - tested else null,
            totalCount = total,
        )
    }

    private fun overallTestsResult(row: Map<String, Any?>, target: Double?): QualityGateTestsResult {
        val total = row.intValue("total_count")
        val passed = row.intValue("passed_count")
        val pct = if (total > 0) passed.toDouble() / total * 100.0 else null
        return QualityGateTestsResult(
            valuePercentage = pct,
            targetPercentage = target,
            isPassed = if (pct != null && target != null) pct >= target else null,
            passedCount = passed,
            failedCount = row.intValue("failed_count"),
            totalCount = total,
        )
    }

    private fun impactTestsResult(row: Map<String, Any?>, target: Double?): QualityGateTestsResult {
        val total = row.intValue("total_count")
        val passed = row.intValue("passed_count")
        return QualityGateTestsResult(
            valuePercentage = if (total > 0) passed.toDouble() / total * 100.0 else null,
            targetPercentage = target,
            isPassed = testsPassed(passed, total, target),
            passedCount = passed,
            failedCount = row.intValue("failed_count"),
            missedCount = row.intValue("missed_count"),
            totalCount = total,
        )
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

    private fun gateStatus(
        hasAnyTarget: Boolean,
        code: QualityGateCodeCoverageResult,
        methods: QualityGateMethodCoverageResult,
        tests: QualityGateTestsResult?,
    ): QualityGateStatus {
        return when {
            !hasAnyTarget -> QualityGateStatus.NOT_SET
            code.isPassed == false || methods.isPassed == false || tests?.isPassed == false -> QualityGateStatus.FAILING
            else -> QualityGateStatus.PASSING
        }
    }

    private fun validateMilestoneAppsSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        MILESTONE_APPS_SORT_FIELDS[normalized]
            ?: throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${MILESTONE_APPS_SORT_FIELDS.keys.joinToString(", ")}"
            )
    }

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
            coverage = CoverageProbesView(
                probesCovered = row.intValue("aggregated_covered_probes"),
                probesTotal = row.intValue("total_probes"),
            ),
            changeCoverage = baselineBuildId?.let { changeCoverage(row) },
            overall = overallGate(row, overallTargets),
            impact = baselineBuildId?.let { impactGate(row, impactTargets) },
        )
    }

    private fun changeCoverage(row: Map<String, Any?>): ChangeCoverageProbesView {
        val isolatedCovered = row.intValue("isolated_covered_change_probes")
        return ChangeCoverageProbesView(
            probesCovered = isolatedCovered,
            probesOther = row.intValue("aggregated_covered_change_probes") - isolatedCovered,
            probesGaps = row.intValue("aggregated_missed_change_probes"),
        )
    }

    private fun overallGate(
        row: Map<String, Any?>,
        targets: OverallQualityGateTargets?,
    ): AppOverallGateStatusView {
        val code = overallCodeCoverage(row, targets?.codeCoverageTargetPercentage)
        val methods = overallMethodCoverage(row, targets?.methodsCoverageTargetPercentage)
        val tests = TestsResultView(
            passedCount = row.intValue("passed_tests"),
            failedCount = row.intValue("failed_tests"),
            totalCount = row.intValue("total_tests"),
        )
        return AppOverallGateStatusView(
            isPassed = checksPassed(
                code.isPassed,
                methods.isPassed,
                testsPassed(tests.passedCount, tests.totalCount, targets?.passedTestsTargetPercentage),
            ),
            codeCoveragePercentage = code,
            methodsCoverage = methods.toView(),
            tests = tests,
        )
    }

    private fun impactGate(
        row: Map<String, Any?>,
        targets: ImpactQualityGateTargets?,
    ): AppOverallGateStatusView {
        val code = impactCodeCoverage(row, targets?.changeCodeCoverageTargetPercentage)
        val methods = impactMethodCoverage(row, targets?.changeMethodsCoverageTargetPercentage)
        val tests = TestsResultView(
            passedCount = row.intValue("impacted_passed_tests"),
            failedCount = row.intValue("impacted_failed_tests"),
            missedCount = row.intValue("impacted_missed_tests"),
            totalCount = row.intValue("impacted_tests"),
        )
        return AppOverallGateStatusView(
            isPassed = checksPassed(
                code.isPassed,
                methods.isPassed,
                testsPassed(tests.passedCount, tests.totalCount, targets?.impactedPassedTestsTargetPercentage),
            ),
            codeCoveragePercentage = code,
            methodsCoverage = methods.toView(),
            tests = tests,
        )
    }

    private fun QualityGateMethodCoverageResult.toView() = MethodsCoverageView(
        valuePercentage = valuePercentage,
        isPassed = isPassed,
        coveredCount = coveredCount,
        totalCount = totalCount,
        missedCount = missedCount,
    )

    private fun testsPassed(passed: Int, total: Int, target: Double?): Boolean? =
        target?.let { total == 0 || passed.toDouble() / total * 100.0 >= it }

    private fun checksPassed(vararg checks: Boolean?): Boolean? {
        val evaluated = checks.filterNotNull()
        return if (evaluated.isEmpty()) null else evaluated.all { it }
    }

    private fun Map<String, Any?>.intValue(key: String): Int = (this[key] as? Number)?.toInt() ?: 0

    companion object {
        private val MILESTONE_APPS_SORT_FIELDS = mapOf(
            "codeCoveragePercentage" to "aggregated_probes_coverage_ratio",
            "methodsCoveragePercentage" to "aggregated_methods_coverage_ratio",
            "testsPassed" to "passed_tests",
            "changeCoveragePercentage" to "aggregated_change_probes_coverage_ratio",
            "changeMethodsCoveragePercentage" to "aggregated_change_methods_coverage_ratio",
            "impactedTests" to "impacted_tests",
        )
    }
}
