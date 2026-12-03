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

import com.epam.drill.admin.config.repository.QualityGateTargetRepository
import com.epam.drill.admin.metrics.repository.MetricsRepository
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.views.*

class ReleaseTrackMetricsServiceImpl(
    private val metricsRepository: MetricsRepository,
    private val qualityGateTargetRepository: QualityGateTargetRepository,
) : ReleaseTrackMetricsService {

    override suspend fun getMilestoneOverallReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): MilestoneReportView {
        val coverageData = metricsRepository.getMilestoneCoverageData(groupId, trackId, milestoneId)
        val targets = qualityGateTargetRepository.getOverallTargets(groupId, trackId, milestoneId)
        val testsData = metricsRepository.getMilestoneTestCounts(groupId, trackId, milestoneId)

        if (coverageData == null) {
            return MilestoneReportView(
                milestoneId = milestoneId,
                baselineMilestoneId = null,
                status = QualityGateStatus.CALCULATING
            )
        }

        val probeCovPct = (coverageData["aggregated_probes_coverage_ratio"] as? Double)?.times(100)
        val methodsCovPct = (coverageData["aggregated_methods_coverage_ratio"] as? Double)?.times(100)
        val testedMethods = (coverageData["aggregated_tested_methods"] as? Number)?.toInt()
        val missedMethods = (coverageData["aggregated_missed_methods"] as? Number)?.toInt()
        val totalMethods = (coverageData["total_methods"] as? Number)?.toInt()

        val coverageTarget = targets?.coverageTargetPercentage
        val methodsTarget = targets?.methodsCoverageTargetPercentage
        val testsTarget = targets?.passedTestsTargetPercentage

        val hasAnyTarget = coverageTarget != null || methodsTarget != null || testsTarget != null

        val codeCoverageResult = QualityGateCodeCoverageResult(
            valuePercentage = probeCovPct,
            targetPercentage = coverageTarget,
            isPassed = if (probeCovPct != null && coverageTarget != null) probeCovPct >= coverageTarget else null,
        )
        val methodCoverageResult = QualityGateMethodCoverageResult(
            valuePercentage = methodsCovPct,
            targetPercentage = methodsTarget,
            isPassed = if (methodsCovPct != null && methodsTarget != null) methodsCovPct >= methodsTarget else null,
            coveredCount = testedMethods,
            totalCount = totalMethods,
            missedCount = missedMethods,
        )
        val testsResult = testsData?.let { tc ->
            val total = (tc["total_count"] as? Number)?.toInt() ?: 0
            val passed = (tc["passed_count"] as? Number)?.toInt() ?: 0
            val failed = (tc["failed_count"] as? Number)?.toInt() ?: 0
            val pct = if (total > 0) passed.toDouble() / total * 100.0 else null
            QualityGateTestsResult(
                valuePercentage = pct,
                targetPercentage = testsTarget,
                isPassed = if (pct != null && testsTarget != null) pct >= testsTarget else null,
                passedCount = passed, failedCount = failed, totalCount = total,
            )
        }

        val status = when {
            !hasAnyTarget -> QualityGateStatus.NOT_SET
            (coverageTarget != null && probeCovPct != null && probeCovPct < coverageTarget) ||
                    (methodsTarget != null && methodsCovPct != null && methodsCovPct < methodsTarget) ||
                    (testsTarget != null && testsResult?.valuePercentage != null && testsResult.valuePercentage < testsTarget)
                -> QualityGateStatus.FAILING

            else -> QualityGateStatus.PASSING
        }

        return MilestoneReportView(
            milestoneId = milestoneId,
            baselineMilestoneId = null,
            status = status,
            codeCoveragePercentage = codeCoverageResult,
            methodsCoverage = methodCoverageResult,
            passedTests = testsResult,
        )
    }
}
