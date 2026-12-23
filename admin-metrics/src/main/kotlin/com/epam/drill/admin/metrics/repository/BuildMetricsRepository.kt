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
package com.epam.drill.admin.metrics.repository

import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.models.SortOrder
import java.time.Instant

interface BuildMetricsRepository {

    suspend fun buildExists(buildId: String): Boolean

    suspend fun getBuildOverallReport(groupId: String, appId: String, buildId: String): Map<String, Any?>?
    suspend fun getBuildImpactReport(groupId: String, appId: String, buildId: String, baselineBuildId: String): Map<String, Any?>?

    suspend fun getGroups(): List<String>

    suspend fun getApplications(groupId: String? = null): List<Map<String, Any?>>
    suspend fun getApplication(groupId: String, appId: String): Map<String, Any?>?

    suspend fun getBuilds(
        groupId: String,
        appId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        commitSha: String? = null,
        buildVersion: String? = null,
        sortBy: BuildSortField? = null,
        sortOrder: SortOrder? = null,
        offset: Int? = null, limit: Int? = null
    ): List<Map<String, Any?>>

    suspend fun getBuildsCount(
        groupId: String, appId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        commitSha: String? = null,
        buildVersion: String? = null,
    ): Long

    suspend fun getAppBranches(
        groupId: String,
        appId: String,
        query: String? = null,
        offset: Int? = null,
        limit: Int? = null,
    ): List<String>

    suspend fun getAppBranchesCount(groupId: String, appId: String, query: String? = null): Long

    suspend fun getAppEnvIds(
        groupId: String,
        appId: String,
        query: String? = null,
        offset: Int? = null,
        limit: Int? = null,
    ): List<String>

    suspend fun getAppEnvIdsCount(groupId: String, appId: String, query: String? = null): Long

    suspend fun getBuildDetail(buildId: String): Map<String, Any?>?

    suspend fun getBuildCoverageSummary(
        buildId: String,
        baselineBuildId: String?,
        envIds: List<String>,
        branches: List<String>,
        testResults: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
    ): Map<String, Any?>?

    suspend fun getBuildTestTypesCoverage(
        buildId: String,
        baselineBuildId: String?,
    ): List<Map<String, Any?>>

    suspend fun getAppCoverageTrends(
        groupId: String,
        appId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        size: Int = 100,
    ): List<Map<String, Any?>>

    suspend fun getAppChangesTrends(
        groupId: String,
        appId: String,
        baselineBuildId: String,
        branches: List<String> = emptyList(),
        envIds: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testProjectIds: List<String> = emptyList(),
        size: Int = 100,
    ): List<Map<String, Any?>>

    suspend fun getChangesSummary(
        buildId: String,
        baselineBuildId: String,
    ): Map<String, Any?>

    suspend fun getSimilarBuilds(buildId: String): List<Map<String, Any?>>

    suspend fun getMethodsWithCoverage(
        buildId: String,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
        packageName: String? = null,
        className: String? = null,
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        offset: Int? = null, limit: Int? = null
    ): List<Map<String, Any?>>

    suspend fun getMethodsCount(
        buildId: String,
        packageNamePattern: String? = null,
        classNamePattern: String? = null,
    ): Long

    suspend fun getPackageCoverage(
        buildId: String,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
    ): List<Map<String, Any?>>

    suspend fun getClassCoverage(
        buildId: String,
        packageName: String? = null,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        offset: Int? = null,
        limit: Int? = null,
    ): List<Map<String, Any?>>

    suspend fun getClassCoverageCount(
        buildId: String,
        packageName: String? = null,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
    ): Long

    suspend fun getChangesWithCoverage(
        buildId: String,
        baselineBuildId: String? = null,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
        packageName: String? = null,
        className: String? = null,
        offset: Int? = null, limit: Int? = null,
        includeDeleted: Boolean? = null,
        includeEqual: Boolean? = null
    ): List<Map<String, Any?>>

    suspend fun getBuildChanges(
        buildId: String,
        baselineBuildId: String,
        groupId: String,
        appId: String,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
        changeTypes: List<String> = emptyList(),
        hasImpactedTests: Boolean? = null,
        methodSignature: String? = null,
        testDefinitionId: String? = null,
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        offset: Int? = null,
        limit: Int? = null,
    ): List<Map<String, Any?>>

    suspend fun getBuildChangesCount(
        buildId: String,
        baselineBuildId: String,
        groupId: String,
        appId: String,
        coverageAppEnvIds: List<String> = emptyList(),
        coverageBranches: List<String> = emptyList(),
        coverageTestResults: List<String> = emptyList(),
        coverageTestProjectIds: List<String> = emptyList(),
        changeTypes: List<String> = emptyList(),
        hasImpactedTests: Boolean? = null,
        methodSignature: String? = null,
        testDefinitionId: String? = null,
    ): Long

    suspend fun getBuildDiffReport(
        buildId: String,
        baselineBuildId: String,
        coverageThreshold: Double,
    ): Map<String, Any?>

    suspend fun getImpactedMethods(
        targetBuildId: String,
        baselineBuildId: String,

        testTaskId: String? = null,
        testTags: List<String> = emptyList(),
        testPathPattern: String? = null,
        testNamePattern: String? = null,
        testProjectId: String? = null,

        packageNamePattern: String? = null,
        methodSignaturePattern: String? = null,
        excludeMethodSignatures: List<String> = emptyList(),

        coverageBranches: List<String> = emptyList(),
        coverageAppEnvIds: List<String> = emptyList(),

        sortBy: String? = null,
        sortOrder: SortOrder? = null,

        offset: Int? = null, limit: Int? = null
    ): List<Map<String, Any?>>

    suspend fun getInstanceDateRange(groupId: String, appId: String, buildId: String): Pair<Instant, Instant>?

    suspend fun deleteAllBuildDataCreatedBefore(groupId: String, timestamp: Instant)

    suspend fun deleteAllDailyDataCreatedBefore(groupId: String, timestamp: Instant)
    suspend fun deleteAllOrphanReferences(groupId: String, timestamp: Instant)

    suspend fun deleteAllAppDataByAppId(groupId: String, appId: String)
    suspend fun deleteAllBuildDataByBuildId(groupId: String, appId: String, buildId: String)

    suspend fun deleteAllGroupDataByGroupId(groupId: String)
}
