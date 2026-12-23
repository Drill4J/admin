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
import com.epam.drill.admin.metrics.views.AppGateStatusView
import com.epam.drill.admin.metrics.views.ChangeCoverageProbesView
import com.epam.drill.admin.metrics.views.CoverageProbesView
import com.epam.drill.admin.metrics.views.MethodsCoverageView
import com.epam.drill.admin.metrics.views.QualityGateCodeCoverageResult
import com.epam.drill.admin.metrics.views.QualityGateMethodCoverageResult
import com.epam.drill.admin.metrics.views.QualityGateStatus
import com.epam.drill.admin.metrics.views.QualityGateTestsResult
import com.epam.drill.admin.metrics.views.TestSessionView
import com.epam.drill.admin.metrics.views.TestTypeEntry
import com.epam.drill.admin.metrics.views.TestTypesChartView
import com.epam.drill.admin.metrics.views.TestsResultView
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.LocalDateTime

internal fun mapToTestSessionView(row: Map<String, Any?>): TestSessionView = TestSessionView(
    testSessionId = row["test_session_id"] as String,
    groupId = row["group_id"] as String,
    appId = row["app_id"] as? String,
    buildId = row["build_id"] as? String,
    testTaskId = row["test_task_id"] as String?,
    testProjectId = row["test_project_id"] as? String,
    sessionStartedAt = (row["session_started_at"] as LocalDateTime?)?.toKotlinLocalDateTime(),
    createdBy = row["created_by"] as String?,
    testDefinitions = (row["test_definitions"] as? Number)?.toInt() ?: 0,
    testLaunches = (row["test_launches"] as? Number)?.toInt() ?: 0,
    result = row["result"] as String,
    testDuration = (row["test_duration"] as? Number)?.toLong() ?: 0L,
    testDurationFormatted = row["test_duration_formatted"] as String,
    failed = (row["failed"] as? Number)?.toInt() ?: 0,
    passed = (row["passed"] as? Number)?.toInt() ?: 0,
    skipped = (row["skipped"] as? Number)?.toInt() ?: 0,
    smartSkipped = (row["smart_skipped"] as? Number)?.toInt() ?: 0,
    success = (row["success"] as? Number)?.toInt() ?: 0,
    successRate = (row["success_rate"] as? Number)?.toDouble() ?: 0.0,
    timeSaved = (row["time_saved"] as? Number)?.toLong() ?: 0L,
    timeSavedFormatted = row["time_saved_formatted"] as String,
)

internal fun impactMethodCoverage(row: Map<String, Any?>, target: Double?): QualityGateMethodCoverageResult {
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

internal fun overallTestsResult(row: Map<String, Any?>, target: Double?): QualityGateTestsResult {
    val total = row.intValue("total_count")
    val passed = row.intValue("passed_count")
    val pct = calcPercentage(passed, total)
    return QualityGateTestsResult(
        valuePercentage = pct,
        targetPercentage = target,
        isPassed = if (pct != null && target != null) pct >= target else null,
        passedCount = passed,
        failedCount = row.intValue("failed_count"),
        totalCount = total,
    )
}

internal fun impactTestsResult(row: Map<String, Any?>, target: Double?): QualityGateTestsResult {
    val total = row.intValue("total_count")
    val passed = row.intValue("passed_count")
    return QualityGateTestsResult(
        valuePercentage = calcPercentage(passed, total),
        targetPercentage = target,
        isPassed = testsPassed(passed, total, target),
        passedCount = passed,
        failedCount = row.intValue("failed_count"),
        missedCount = row.intValue("missed_count"),
        totalCount = total,
    )
}

internal fun coverageProbes(row: Map<String, Any?>): CoverageProbesView = CoverageProbesView(
    probesCovered = row.intValue("aggregated_covered_probes"),
    probesTotal = row.intValue("total_probes"),
)

internal fun changeCoverage(row: Map<String, Any?>): ChangeCoverageProbesView {
    val isolatedCovered = row.intValue("isolated_covered_change_probes")
    return ChangeCoverageProbesView(
        probesCovered = isolatedCovered,
        probesOther = row.intValue("aggregated_covered_change_probes") - isolatedCovered,
        probesGaps = row.intValue("aggregated_missed_change_probes"),
    )
}

internal fun codeCoverageResult(ratio: Any?, target: Double?): QualityGateCodeCoverageResult {
    val pct = (ratio as? Double)?.times(100)
    return QualityGateCodeCoverageResult(
        valuePercentage = pct,
        targetPercentage = target,
        isPassed = if (pct != null && target != null) pct >= target else null,
    )
}

internal fun overallCodeCoverage(row: Map<String, Any?>, target: Double?) = codeCoverageResult(
    ratio = row["aggregated_probes_coverage_ratio"],
    target = target,
)

internal fun methodCoverageResult(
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

internal fun overallMethodCoverage(row: Map<String, Any?>, target: Double?) = methodCoverageResult(
    ratio = row["aggregated_methods_coverage_ratio"],
    target = target,
    coveredCount = row["aggregated_tested_methods"],
    missedCount = row["aggregated_missed_methods"],
    totalCount = row["total_methods"],
)

internal fun impactCodeCoverage(row: Map<String, Any?>, target: Double?) = codeCoverageResult(
    ratio = row["aggregated_change_probes_coverage_ratio"],
    target = target,
)

internal fun gateStatus(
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


internal fun QualityGateMethodCoverageResult.toView() = MethodsCoverageView(
    valuePercentage = valuePercentage,
    isPassed = isPassed,
    coveredCount = coveredCount,
    totalCount = totalCount,
    missedCount = missedCount,
)

internal fun overallGate(
    row: Map<String, Any?>,
    targets: OverallQualityGateTargets?,
): AppGateStatusView {
    val code = overallCodeCoverage(row, targets?.codeCoverageTargetPercentage)
    val methods = overallMethodCoverage(row, targets?.methodsCoverageTargetPercentage)
    val tests = TestsResultView(
        passedCount = row.intValue("passed_tests"),
        failedCount = row.intValue("failed_tests"),
        totalCount = row.intValue("total_tests"),
    )
    return AppGateStatusView(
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

internal fun impactGate(
    row: Map<String, Any?>,
    targets: ImpactQualityGateTargets?,
): AppGateStatusView {
    val code = impactCodeCoverage(row, targets?.changeCodeCoverageTargetPercentage)
    val methods = impactMethodCoverage(row, targets?.changeMethodsCoverageTargetPercentage)
    val tests = TestsResultView(
        passedCount = row.intValue("impacted_passed_tests"),
        failedCount = row.intValue("impacted_failed_tests"),
        missedCount = row.intValue("impacted_missed_tests"),
        totalCount = row.intValue("impacted_tests"),
    )
    return AppGateStatusView(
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

internal fun testsPassed(passed: Int, total: Int, target: Double?): Boolean? =
    target?.let { total == 0 || passed.toDouble() / total * 100.0 >= it }

internal fun checksPassed(vararg checks: Boolean?): Boolean? {
    val evaluated = checks.filterNotNull()
    return if (evaluated.isEmpty()) null else evaluated.all { it }
}

internal fun Map<String, Any?>.intValue(key: String): Int = (this[key] as? Number)?.toInt() ?: 0

internal fun Map<String, Any?>.doubleOrNull(key: String): Double? = (this[key] as? Number)?.toDouble()

internal fun Map<String, Any?>.overallTargets() = OverallQualityGateTargets(
    codeCoverageTargetPercentage = doubleOrNull("code_coverage_target_percentage"),
    methodsCoverageTargetPercentage = doubleOrNull("method_coverage_target_percentage"),
    passedTestsTargetPercentage = doubleOrNull("tests_passed_target_percentage"),
)

internal fun Map<String, Any?>.impactTargets() = ImpactQualityGateTargets(
    changeCodeCoverageTargetPercentage = doubleOrNull("change_coverage_target_percentage"),
    changeMethodsCoverageTargetPercentage = doubleOrNull("change_methods_coverage_target_percentage"),
    impactedPassedTestsTargetPercentage = doubleOrNull("impacted_tests_passed_target_percentage"),
)

internal fun testTypesChartView(
    totalProbes: Int,
    coveredProbes: Int,
    rows: List<Map<String, Any?>>,
    coveredColumn: String,
) = TestTypesChartView(
    probesCovered = coveredProbes,
    probesTotal = totalProbes,
    valuePercentage = calcPercentage(coveredProbes, totalProbes),
    byTestType = rows.map { row ->
        val covered = row.intValue(coveredColumn)
        TestTypeEntry(
            testType = row["test_type"] as String,
            probesCovered = covered,
            probesTotal = totalProbes,
            valuePercentage = calcPercentage(covered, totalProbes),
        )
    },
)

internal fun calcPercentage(covered: Int, total: Int): Double? =
    if (total > 0) covered.toDouble() / total * 100.0 else null
