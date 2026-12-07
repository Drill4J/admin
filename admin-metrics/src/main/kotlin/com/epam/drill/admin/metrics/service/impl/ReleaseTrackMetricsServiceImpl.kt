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

import com.epam.drill.admin.config.repository.MilestoneRepository
import com.epam.drill.admin.config.repository.MilestoneQualityGateTargetRepository
import com.epam.drill.admin.metrics.config.MetricsConfig
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.MetricsRepository
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.views.*

class ReleaseTrackMetricsServiceImpl(
    private val metricsRepository: MetricsRepository,
    private val milestoneQualityGateTargetRepository: MilestoneQualityGateTargetRepository,
    private val milestoneRepository: MilestoneRepository,
) : ReleaseTrackMetricsService {

    override suspend fun getMilestoneOverallReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): MilestoneReportView {
        val coverageData = metricsRepository.getMilestoneCoverageData(groupId, trackId, milestoneId)
        val targets = milestoneQualityGateTargetRepository.getOverallTargets(groupId, trackId, milestoneId)
        val testsData = metricsRepository.getMilestoneTestCounts(groupId, trackId, milestoneId)

        if (coverageData == null) {
            return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = null,
                status = QualityGateStatus.CALCULATING
            )
        }

        val codeCoverageResult = codeCoverageResult(
            ratio = coverageData["aggregated_probes_coverage_ratio"],
            target = targets?.coverageTargetPercentage,
        )
        val methodCoverageResult = methodCoverageResult(
            ratio = coverageData["aggregated_methods_coverage_ratio"],
            target = targets?.methodsCoverageTargetPercentage,
            coveredCount = coverageData["aggregated_tested_methods"],
            missedCount = coverageData["aggregated_missed_methods"],
            totalCount = coverageData["total_methods"],
        )
        val testsResult = testsData?.let { tc ->
            val total = (tc["total_count"] as? Number)?.toInt() ?: 0
            val passed = (tc["passed_count"] as? Number)?.toInt() ?: 0
            val failed = (tc["failed_count"] as? Number)?.toInt() ?: 0
            val pct = if (total > 0) passed.toDouble() / total * 100.0 else null
            val target = targets?.passedTestsTargetPercentage
            QualityGateTestsResult(
                valuePercentage = pct,
                targetPercentage = target,
                isPassed = if (pct != null && target != null) pct >= target else null,
                passedCount = passed, failedCount = failed, totalCount = total,
            )
        }

        return MilestoneReportView(
            milestoneId = milestoneId,
            baselineMilestoneId = null,
            status = gateStatus(
                hasAnyTarget = targets != null && (targets.coverageTargetPercentage != null ||
                        targets.methodsCoverageTargetPercentage != null ||
                        targets.passedTestsTargetPercentage != null),
                code = codeCoverageResult, methods = methodCoverageResult, tests = testsResult,
            ),
            codeCoveragePercentage = codeCoverageResult,
            methodsCoverage = methodCoverageResult,
            passedTests = testsResult,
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

        val coverageData = metricsRepository.getMilestoneChangeCoverageData(groupId, trackId, milestoneId, baselineId)
            ?: return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = baselineId,
                status = QualityGateStatus.CALCULATING
            )
        val targets = milestoneQualityGateTargetRepository.getImpactTargets(groupId, trackId, milestoneId)
        val testsData = metricsRepository.getMilestoneImpactedTestCounts(groupId, trackId, milestoneId, baselineId)

        val codeCoverageResult = codeCoverageResult(
            ratio = coverageData["aggregated_change_probes_coverage_ratio"],
            target = targets?.coverageTargetPercentage,
        )
        val totalChangeMethods = (coverageData["total_change_methods"] as? Number)?.toInt()
        val testedChangeMethods = (coverageData["aggregated_tested_change_methods"] as? Number)?.toInt()
        val methodCoverageResult = methodCoverageResult(
            ratio = coverageData["aggregated_change_methods_coverage_ratio"],
            target = targets?.methodsCoverageTargetPercentage,
            coveredCount = testedChangeMethods,
            missedCount = coverageData["aggregated_missed_change_methods"]
                ?: if (totalChangeMethods != null && testedChangeMethods != null) totalChangeMethods - testedChangeMethods else null,
            totalCount = totalChangeMethods,
        )
        val testsResult = testsData?.let { tc ->
            val total = (tc["total_count"] as? Number)?.toInt() ?: 0
            val passed = (tc["passed_count"] as? Number)?.toInt() ?: 0
            val failed = (tc["failed_count"] as? Number)?.toInt() ?: 0
            val missed = (tc["missed_count"] as? Number)?.toInt() ?: 0
            val pct = if (total > 0) passed.toDouble() / total * 100.0 else null
            val target = targets?.passedTestsTargetPercentage
            QualityGateTestsResult(
                valuePercentage = pct,
                targetPercentage = target,
                // No impacted tests means there is nothing to fail the check
                isPassed = target?.let { pct == null || pct >= it },
                passedCount = passed, failedCount = failed, missedCount = missed, totalCount = total,
            )
        }

        return MilestoneReportView(
            milestoneId = milestoneId,
            baselineMilestoneId = baselineId,
            status = gateStatus(
                hasAnyTarget = targets != null && (targets.coverageTargetPercentage != null ||
                        targets.methodsCoverageTargetPercentage != null ||
                        targets.passedTestsTargetPercentage != null),
                code = codeCoverageResult, methods = methodCoverageResult, tests = testsResult,
            ),
            codeCoveragePercentage = codeCoverageResult,
            methodsCoverage = methodCoverageResult,
            passedTests = testsResult,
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
}
