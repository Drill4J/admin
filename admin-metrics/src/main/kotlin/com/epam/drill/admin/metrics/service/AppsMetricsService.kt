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
package com.epam.drill.admin.metrics.service

import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.models.CoverageCriteria
import com.epam.drill.admin.metrics.models.MethodCriteria
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.models.TestCriteria
import com.epam.drill.admin.metrics.views.*

interface AppsMetricsService {
    suspend fun getGroups(): List<String>

    suspend fun getApplications(
        groupId: String? = null,
    ): List<ApplicationView>

    suspend fun getApplication(groupId: String, appId: String): ApplicationView

    suspend fun getBuilds(
        groupId: String,
        appId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        commitSha: String? = null,
        buildVersion: String? = null,
        sortBy: BuildSortField? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<BuildView>

    suspend fun getAppBranches(
        groupId: String,
        appId: String,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<String>

    suspend fun getAppEnvIds(
        groupId: String,
        appId: String,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<String>

    suspend fun getAppTestTags(
        groupId: String,
        appId: String,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<String>

    suspend fun getBuildDetail(buildId: String): BuildDetailView

    suspend fun getBuildCoverageByProbes(
        buildId: String,
        baselineBuildId: String? = null,
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
    ): CoverageUnitSummaryView

    suspend fun getBuildCoverageByMethods(
        buildId: String,
        baselineBuildId: String? = null,
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
    ): CoverageUnitSummaryView

    suspend fun getBuildOverallReport(groupId: String, appId: String, buildId: String): BuildReportView
    suspend fun getBuildImpactReport(groupId: String, appId: String, buildId: String, baselineBuildId: String): BuildReportView

    suspend fun getBuildTestTypesOverallChart(buildId: String): TestTypesChartView

    suspend fun getBuildTestTypesImpactChart(
        buildId: String,
        baselineBuildId: String?,
    ): TestTypesChartView

    suspend fun getChangesSummary(
        buildId: String,
        baselineBuildId: String,
    ): ChangesSummaryView

    suspend fun getAppCoverageTrends(
        groupId: String,
        appId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        size: Int? = null,
    ): List<CoverageTrendPointView>

    suspend fun getAppChangesTrends(
        groupId: String,
        appId: String,
        baselineBuildId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        size: Int? = null,
    ): List<ChangesTrendPointView>

    suspend fun getSimilarBuilds(buildId: String): List<SimilarBuildView>

    suspend fun getBuildTestSessionStats(buildId: String): BuildTestSessionStatsView

    suspend fun getBuildTestSessions(
        groupId: String,
        buildId: String,
        testTaskIds: List<String> = emptyList(),
        createdBys: List<String> = emptyList(),
        results: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestSessionView>

    suspend fun getCoverageTreemap(
        buildId: String,
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testTags: List<String>,
        packageNamePattern: String? = null,
        classNamePattern: String? = null,
        rootId: String? = null,
        testSessionId: String? = null,
        testDefinitionId: String? = null,
        includeOtherBuilds: Boolean = true,
    ): List<Any>

    suspend fun getChangesCoverageTreemap(
        buildId: String,
        baselineBuildId: String,
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        packageNamePattern: String? = null,
        classNamePattern: String? = null,
        rootId: String? = null,
        includeDeleted: Boolean? = null,
        includeEqual: Boolean? = null,
        includeOtherBuilds: Boolean = true,
    ): List<Any>

    suspend fun getBuildDiffReport(
        groupId: String,
        appId: String,
        instanceId: String?,
        commitSha: String?,
        buildVersion: String?,
        baselineInstanceId: String?,
        baselineCommitSha: String?,
        baselineBuildVersion: String?,
        coverageThreshold: Double,
    ): Map<String, Any?>

    // TODO: discuss with team later — replaces main's getChanges() (/changes slim method-diff API).
    suspend fun getBuildChanges(
        groupId: String,
        appId: String,
        buildId: String,
        baselineBuildId: String,
        testResults: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        changeTypes: List<String> = emptyList(),
        hasImpactedTests: Boolean? = null,
        methodSignature: String? = null,
        testDefinitionId: String? = null,
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int?,
        pageSize: Int?,
    ): PagedList<BuildChangeView>

    suspend fun getCoverage(
        groupId: String,
        appId: String,
        buildId: String,
        testTags: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        packageNamePattern: String? = null,
        classNamePattern: String? = null,
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
        testSessionId: String? = null,
        testDefinitionId: String? = null,
    ): PagedList<MethodView>

    suspend fun getCoverageByPackage(
        buildId: String,
        testResults: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
    ): List<PackageCoverageView>

    suspend fun getCoverageByClass(
        buildId: String,
        packageName: String? = null,
        testTags: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        branches: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
        testSessionId: String? = null,
        testDefinitionId: String? = null,
    ): PagedList<ClassCoverageView>

    suspend fun getImpactedTests(
        buildId: String,
        baselineBuildId: String,
        testCriteria: TestCriteria = TestCriteria.NONE,
        methodCriteria: MethodCriteria = MethodCriteria.NONE,
        coverageCriteria: CoverageCriteria = CoverageCriteria.NONE,
        impactStatuses: List<TestImpactStatus> = listOf(TestImpactStatus.IMPACTED),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestView>

    suspend fun getImpactedTestsFilterOptions(
        buildId: String,
        baselineBuildId: String,
        methodCriteria: MethodCriteria = MethodCriteria.NONE,
        coverageCriteria: CoverageCriteria = CoverageCriteria.NONE,
    ): ImpactedTestsFilterOptionsView

    suspend fun getImpactedMethods(
        buildId: String,
        baselineBuildId: String,
        testCriteria: TestCriteria = TestCriteria.NONE,
        methodCriteria: MethodCriteria = MethodCriteria.NONE,
        coverageCriteria: CoverageCriteria = CoverageCriteria.NONE,
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<MethodView>
}
