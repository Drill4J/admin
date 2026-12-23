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

import com.epam.drill.admin.common.exception.BuildNotFound
import com.epam.drill.admin.common.exception.ResourceNotFoundException
import com.epam.drill.admin.common.service.generateBuildId
import com.epam.drill.admin.common.service.parseBuildId
import com.epam.drill.admin.etl.service.EtlService
import com.epam.drill.admin.metrics.config.MetricsConfig
import com.epam.drill.admin.metrics.config.MetricsDatabaseConfig.transaction
import com.epam.drill.admin.metrics.config.MetricsServiceUiLinksConfig
import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.models.CoverageCriteria
import com.epam.drill.admin.metrics.models.MethodCriteria
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.models.TestCriteria
import com.epam.drill.admin.metrics.repository.BuildMetricsRepository
import com.epam.drill.admin.metrics.repository.TestMetricsRepository
import com.epam.drill.admin.metrics.service.AppsMetricsService
import com.epam.drill.admin.metrics.util.packageNameFromClassName
import com.epam.drill.admin.metrics.util.simpleClassName
import com.epam.drill.admin.metrics.views.*
import kotlinx.datetime.toKotlinLocalDateTime
import kotlinx.serialization.json.JsonElement
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDateTime

class AppsMetricsServiceImpl(
    private val buildMetricsRepository: BuildMetricsRepository,
    private val testMetricsRepository: TestMetricsRepository,
    private val metricsServiceUiLinksConfig: MetricsServiceUiLinksConfig,
    private val metricsConfig: MetricsConfig,
    private val etlService: EtlService,
) : AppsMetricsService {

    override suspend fun getGroups(): List<String> = transaction {
        buildMetricsRepository.getGroups()
    }

    override suspend fun getApplications(groupId: String?): List<ApplicationView> {
        return transaction {
            buildMetricsRepository.getApplications(groupId).map {
                ApplicationView(
                    groupId = it["group_id"] as String,
                    appId = it["app_id"] as String,
                )
            }
        }
    }

    override suspend fun getApplication(groupId: String, appId: String): ApplicationView = transaction {
        val application = buildMetricsRepository.getApplication(groupId, appId)
            ?: throw ResourceNotFoundException("Application $appId not found in group $groupId")
        ApplicationView(
            groupId = application["group_id"] as String,
            appId = application["app_id"] as String,
        )
    }

    override suspend fun getBuilds(
        groupId: String,
        appId: String,
        branches: List<String>,
        envIds: List<String>,
        commitSha: String?,
        buildVersion: String?,
        sortBy: BuildSortField?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<BuildView> {
        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            buildMetricsRepository.getBuilds(
                groupId, appId,
                branches, envIds,
                commitSha,
                buildVersion,
                sortBy,
                sortOrder,
                offset, limit
            ).map {
                BuildView(
                    id = it["build_id"] as String,
                    groupId = it["group_id"] as String,
                    appId = it["app_id"] as String,
                    buildVersion = it["build_version"] as String?,
                    branch = it["branch"] as String?,
                    envIds = (it["app_env_ids"] as List<String>?) ?: emptyList(),
                    commitSha = it["commit_sha"] as String?,
                    commitDate = (it["committed_at"] as LocalDateTime?)?.toKotlinLocalDateTime(),
                    commitMessage = it["commit_message"] as String?,
                    commitAuthor = it["commit_author"] as String?,
                    validationStatus = it["validation_status"] as String?,
                    agentVersion = it["agent_version"] as String?,
                    agentEnv = it["agent_env"] as? JsonElement,
                    agentParams = it["agent_params"] as? JsonElement,
                )
            }
        } withTotal {
            buildMetricsRepository.getBuildsCount(
                groupId, appId,
                branches, envIds,
                commitSha,
                buildVersion,
            )
        }
    }

    override suspend fun getAppBranches(
        groupId: String,
        appId: String,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<String> = transaction {
        pagedStringList(page, pageSize, { offset, limit ->
            buildMetricsRepository.getAppBranches(groupId, appId, query, offset, limit)
        }) {
            buildMetricsRepository.getAppBranchesCount(groupId, appId, query)
        }
    }

    override suspend fun getAppEnvIds(
        groupId: String,
        appId: String,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<String> = transaction {
        pagedStringList(page, pageSize, { offset, limit ->
            buildMetricsRepository.getAppEnvIds(groupId, appId, query, offset, limit)
        }) {
            buildMetricsRepository.getAppEnvIdsCount(groupId, appId, query)
        }
    }

    override suspend fun getAppTestTags(
        groupId: String,
        appId: String,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<String> = transaction {
        pagedStringList(page, pageSize, { offset, limit ->
            testMetricsRepository.getAppTestTags(groupId, appId, query, offset, limit)
        }) {
            testMetricsRepository.getAppTestTagsCount(groupId, appId, query)
        }
    }

    override suspend fun getBuildDetail(buildId: String): BuildDetailView = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        val row = buildMetricsRepository.getBuildDetail(buildId)
            ?: throw BuildNotFound("Build info not found for $buildId")
        mapToBuildDetailView(row)
    }

    override suspend fun getBuildCoverageByProbes(
        buildId: String,
        baselineBuildId: String?,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        testResults: List<String>
    ): CoverageUnitSummaryView = transaction {
        getBuildCoverageUnitSummary(
            buildId,
            baselineBuildId,
            envIds,
            branches,
            testResults,
            testProjectIds,
            CoverageUnit.PROBES
        )
    }

    override suspend fun getBuildCoverageByMethods(
        buildId: String,
        baselineBuildId: String?,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        testResults: List<String>
    ): CoverageUnitSummaryView = transaction {
        getBuildCoverageUnitSummary(
            buildId,
            baselineBuildId,
            envIds,
            branches,
            testResults,
            testProjectIds,
            CoverageUnit.METHODS
        )
    }

    private suspend fun getBuildCoverageUnitSummary(
        buildId: String,
        baselineBuildId: String?,
        envIds: List<String>,
        branches: List<String>,
        testResults: List<String>,
        testProjectIds: List<String>,
        unit: CoverageUnit,
    ): CoverageUnitSummaryView {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        baselineBuildId?.takeIf { it.isNotBlank() }?.let {
            if (!buildMetricsRepository.buildExists(it)) {
                throw BuildNotFound("Baseline build info not found for $it")
            }
        }
        val row = buildMetricsRepository.getBuildCoverageSummary(
            buildId, baselineBuildId, envIds, branches, testResults, testProjectIds
        )
        return CoverageUnitSummaryView(slices = mapToCoverageUnitSlices(row, unit))
    }

    override suspend fun getBuildOverallReport(groupId: String, appId: String, buildId: String): BuildReportView = transaction {
        val report = buildMetricsRepository.getBuildOverallReport(groupId, appId, buildId)
            ?: return@transaction BuildReportView(
                appId = appId, buildId = buildId, baselineBuildId = null,
                status = QualityGateStatus.CALCULATING,
            )
        val targets = report.overallTargets()
        val hasAnyTarget = targets.codeCoverageTargetPercentage != null ||
                targets.methodsCoverageTargetPercentage != null ||
                targets.passedTestsTargetPercentage != null
        buildReport(
            appId = appId, buildId = buildId, baselineBuildId = null,
            hasAnyTarget = hasAnyTarget,
            code = overallCodeCoverage(report, targets.codeCoverageTargetPercentage),
            methods = overallMethodCoverage(report, targets.methodsCoverageTargetPercentage),
            tests = overallTestsResult(report, targets.passedTestsTargetPercentage),
        )
    }

    override suspend fun getBuildImpactReport(groupId: String, appId: String, buildId: String, baselineBuildId: String): BuildReportView = transaction {
        val report = buildMetricsRepository.getBuildImpactReport(groupId, appId, buildId, baselineBuildId)
            ?: return@transaction BuildReportView(
                appId = appId, buildId = buildId, baselineBuildId = baselineBuildId,
                status = QualityGateStatus.CALCULATING,
            )
        val targets = report.impactTargets()
        val hasAnyTarget = targets.changeCodeCoverageTargetPercentage != null ||
                targets.changeMethodsCoverageTargetPercentage != null ||
                targets.impactedPassedTestsTargetPercentage != null
        buildReport(
            appId = appId, buildId = buildId, baselineBuildId = baselineBuildId,
            hasAnyTarget = hasAnyTarget,
            code = impactCodeCoverage(report, targets.changeCodeCoverageTargetPercentage),
            methods = impactMethodCoverage(report, targets.changeMethodsCoverageTargetPercentage),
            tests = impactTestsResult(report, targets.impactedPassedTestsTargetPercentage),
        )
    }

    private fun buildReport(
        appId: String,
        buildId: String?,
        baselineBuildId: String?,
        hasAnyTarget: Boolean,
        code: QualityGateCodeCoverageResult,
        methods: QualityGateMethodCoverageResult,
        tests: QualityGateTestsResult?,
    ) = BuildReportView(
        appId = appId,
        buildId = buildId,
        baselineBuildId = baselineBuildId,
        status = gateStatus(hasAnyTarget, code, methods, tests),
        codeCoveragePercentage = code,
        methodsCoverage = methods,
        passedTests = tests,
    )

    private enum class CoverageUnit { PROBES, METHODS }

    override suspend fun getBuildTestTypesOverallChart(
        buildId: String,
    ): TestTypesChartView = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        val coverage = buildMetricsRepository.getBuildCoverageSummary(
            buildId, null, emptyList(), emptyList()
        )
        val rows = buildMetricsRepository.getBuildTestTypesCoverage(buildId, null)

        testTypesChartView(
            totalProbes = coverage?.intValue("total_probes") ?: 0,
            coveredProbes = coverage?.intValue("aggregated_covered_probes") ?: 0,
            rows = rows,
            coveredColumn = "aggregated_covered_probes",
        )
    }

    override suspend fun getBuildTestTypesImpactChart(
        buildId: String,
        baselineBuildId: String?,
    ): TestTypesChartView = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        if (baselineBuildId.isNullOrBlank()) {
            return@transaction TestTypesChartView(
                probesCovered = 0,
                probesTotal = 0,
                valuePercentage = null,
                byTestType = emptyList(),
            )
        }
        if (!buildMetricsRepository.buildExists(baselineBuildId)) {
            throw BuildNotFound("Baseline build info not found for $baselineBuildId")
        }
        val coverage = buildMetricsRepository.getBuildCoverageSummary(
            buildId, baselineBuildId, emptyList(), emptyList()
        )
        val rows = buildMetricsRepository.getBuildTestTypesCoverage(buildId, baselineBuildId)

        testTypesChartView(
            totalProbes = coverage?.intValue("total_change_probes") ?: 0,
            coveredProbes = coverage?.intValue("aggregated_covered_change_probes") ?: 0,
            rows = rows,
            coveredColumn = "aggregated_covered_change_probes",
        )
    }

    override suspend fun getChangesSummary(
        buildId: String,
        baselineBuildId: String,
    ): ChangesSummaryView = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        if (!buildMetricsRepository.buildExists(baselineBuildId)) {
            throw BuildNotFound("Baseline build info not found for $baselineBuildId")
        }
        val row = buildMetricsRepository.getChangesSummary(buildId, baselineBuildId)
        val parsedBuildId = parseBuildId(buildId)
        val impactedTests = testMetricsRepository.getImpactedTestsCount(
            targetBuildId = buildId,
            baselineBuildId = baselineBuildId,
            impactStatuses = listOf(TestImpactStatus.IMPACTED),
        )
        val impactedMethods = buildMetricsRepository.getBuildChangesCount(
            buildId = buildId,
            baselineBuildId = baselineBuildId,
            groupId = parsedBuildId.groupId,
            appId = parsedBuildId.appId,
            hasImpactedTests = true,
        )
        ChangesSummaryView(
            modifiedMethods = (row["modified_methods"] as? Number)?.toInt() ?: 0,
            newMethods = (row["new_methods"] as? Number)?.toInt() ?: 0,
            deletedMethods = (row["deleted_methods"] as? Number)?.toInt() ?: 0,
            impactedTests = impactedTests.toInt(),
            impactedMethods = impactedMethods.toInt(),
        )
    }

    override suspend fun getAppCoverageTrends(
        groupId: String,
        appId: String,
        branches: List<String>,
        envIds: List<String>,
        testResults: List<String>,
        testProjectIds: List<String>,
        size: Int?,
    ): List<CoverageTrendPointView> = transaction {
        buildMetricsRepository.getAppCoverageTrends(
            groupId = groupId,
            appId = appId,
            branches = branches,
            envIds = envIds,
            testResults = testResults,
            testProjectIds = testProjectIds,
            size = normalizeTrendSize(size),
        ).map { row ->
            val isolated = ratioToPercent(row["isolated_probes_coverage_ratio"])
            val aggregated = ratioToPercent(row["aggregated_probes_coverage_ratio"])
                .coerceAtLeast(isolated)
            CoverageTrendPointView(
                buildId = row["build_id"] as String,
                buildLabel = row["build_label"] as? String ?: row["build_id"] as String,
                buildDate = (row["build_date"] as LocalDateTime?)?.toKotlinLocalDateTime(),
                isolatedCoveragePercent = isolated,
                otherBuildsCoveragePercent = (aggregated - isolated).coerceAtLeast(0.0),
                aggregatedCoveragePercent = aggregated,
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
        size: Int?
    ): List<ChangesTrendPointView> = transaction {
        require(baselineBuildId.isNotBlank()) {
            "baselineBuildId is required for changes trends"
        }
        if (!buildMetricsRepository.buildExists(baselineBuildId)) {
            throw BuildNotFound("Baseline build info not found for $baselineBuildId")
        }
        buildMetricsRepository.getAppChangesTrends(
            groupId = groupId,
            appId = appId,
            baselineBuildId = baselineBuildId,
            branches = branches,
            envIds = envIds,
            testResults = testResults,
            testProjectIds = testProjectIds,
            size = normalizeTrendSize(size),
        ).map { row ->
            val coveredProbes = (row["isolated_covered_probes"] as? Number)?.toInt() ?: 0
            val aggregatedProbes = (row["aggregated_covered_probes"] as? Number)?.toInt() ?: 0
            val coveredMethods = (row["isolated_tested_methods"] as? Number)?.toInt() ?: 0
            val aggregatedMethods = (row["aggregated_tested_methods"] as? Number)?.toInt() ?: 0
            ChangesTrendPointView(
                buildId = row["build_id"] as String,
                buildLabel = row["build_label"] as? String ?: row["build_id"] as String,
                buildDate = (row["build_date"] as LocalDateTime?)?.toKotlinLocalDateTime(),
                totalProbes = (row["total_probes"] as? Number)?.toInt() ?: 0,
                coveredProbes = coveredProbes,
                coveredInOtherBuildsProbes = aggregatedProbes.coerceAtLeast(coveredProbes),
                totalMethods = (row["total_methods"] as? Number)?.toInt() ?: 0,
                coveredMethods = coveredMethods,
                coveredInOtherBuildsMethods = aggregatedMethods.coerceAtLeast(coveredMethods),
            )
        }
    }

    override suspend fun getSimilarBuilds(buildId: String): List<SimilarBuildView> = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        buildMetricsRepository.getSimilarBuilds(buildId).map { row ->
            val equalMethods = (row["target_equal_methods"] as? Number)?.toLong() ?: 0
            val totalMethods = (row["target_total_methods"] as? Number)?.toLong() ?: 0
            val identityRatio = (row["identity_ratio"] as? Number)?.toDouble() ?: 0.0
            SimilarBuildView(
                buildId = row["build_id"] as String,
                versionId = row["version_id"] as? String,
                buildVersion = row["build_version"] as? String,
                branch = row["branch"] as? String,
                identityRatio = identityRatio,
                changesDescription = "$equalMethods / $totalMethods methods (${(identityRatio * 100).toInt()}%)",
            )
        }
    }

    override suspend fun getBuildTestSessionStats(buildId: String): BuildTestSessionStatsView = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        val row = testMetricsRepository.getBuildTestSessionStats(buildId)
        BuildTestSessionStatsView(
            sessionCount = (row["session_count"] as? Number)?.toInt() ?: 0,
            testRunCount = (row["test_run_count"] as? Number)?.toInt() ?: 0,
        )
    }

    override suspend fun getBuildTestSessions(
        groupId: String,
        buildId: String,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        testProjectIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestSessionView> = transaction {
        val validatedSortBy = validateTestSessionSortBy(sortBy)
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getBuildTestSessions(
                groupId = groupId,
                buildId = buildId,
                testTaskIds = testTaskIds,
                createdBys = createdBys,
                results = results,
                testProjectIds = testProjectIds,
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            ).map(::mapToTestSessionView)
        } withTotal {
            testMetricsRepository.getBuildTestSessionsCount(
                groupId = groupId,
                buildId = buildId,
                testTaskIds = testTaskIds,
                createdBys = createdBys,
                results = results,
                testProjectIds = testProjectIds,
            )
        }
    }

    override suspend fun getCoverageTreemap(
        buildId: String,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        testResults: List<String>,
        testTags: List<String>,
        packageNamePattern: String?,
        classNamePattern: String?,
        rootId: String?,
        testSessionId: String?,
        testDefinitionId: String?,
        includeOtherBuilds: Boolean,
    ): List<Any> {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        val methodCriteria = MethodCriteria(
            packageName = packageNamePattern,
            className = classNamePattern
        )

        val data = when {
            testDefinitionId != null -> {
                val resolvedTestSessionId = testSessionId
                    ?: throw IllegalArgumentException("testSessionId is required when testDefinitionId is specified")
                testMetricsRepository.getMethodsWithCoverageByTestDefinition(
                    buildId = buildId,
                    testSessionId = resolvedTestSessionId,
                    testDefinitionId = testDefinitionId,
                    packageNamePattern = methodCriteria.packageNamePattern,
                    methodSignaturePattern = methodCriteria.signaturePattern,
                    coverageAppEnvIds = envIds,
                )
            }

            testSessionId != null -> {
                testMetricsRepository.getMethodsWithCoverageByTestSession(
                    buildId = buildId,
                    testSessionId = testSessionId,
                    packageNamePattern = methodCriteria.packageNamePattern,
                    methodSignaturePattern = methodCriteria.signaturePattern,
                    coverageAppEnvIds = envIds,
                    testTags = testTags,
                )
            }

            else -> {
                buildMetricsRepository.getMethodsWithCoverage(
                    buildId = buildId,
                    coverageAppEnvIds = envIds,
                    coverageBranches = branches,
                    coverageTestResults = testResults,
                    coverageTestProjectIds = testProjectIds,
                    packageName = packageNamePattern?.takeIf { it.isNotBlank() },
                    className = classNamePattern?.takeIf { it.isNotBlank() }
                )
            }
        }

        return buildTree(
            data,
            rootId,
            if (includeOtherBuilds) TreemapCoveredProbesKey.AGGREGATED else TreemapCoveredProbesKey.ISOLATED,
        )
    }

    override suspend fun getChangesCoverageTreemap(
        buildId: String,
        baselineBuildId: String,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        testResults: List<String>,
        packageNamePattern: String?,
        classNamePattern: String?,
        rootId: String?,
        includeDeleted: Boolean?,
        includeEqual: Boolean?,
        includeOtherBuilds: Boolean,
    ): List<Any> {

        if (!buildMetricsRepository.buildExists(baselineBuildId)) {
            throw BuildNotFound("Baseline build info not found for $baselineBuildId")
        }

        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }

        val data = buildMetricsRepository.getChangesWithCoverage(
            buildId = buildId,
            baselineBuildId = baselineBuildId,
            coverageAppEnvIds = envIds,
            coverageBranches = branches,
            coverageTestResults = testResults,
            coverageTestProjectIds = testProjectIds,
            packageName = packageNamePattern?.takeIf { it.isNotBlank() },
            className = classNamePattern?.takeIf { it.isNotBlank() },
            includeDeleted = includeDeleted?.takeIf { it },
            includeEqual = includeEqual?.takeIf { it },
        )

        return buildTree(
            data,
            rootId,
            if (includeOtherBuilds) TreemapCoveredProbesKey.AGGREGATED else TreemapCoveredProbesKey.ISOLATED,
        )
    }

    override suspend fun getBuildDiffReport(
        groupId: String,
        appId: String,
        instanceId: String?,
        commitSha: String?,
        buildVersion: String?,
        baselineInstanceId: String?,
        baselineCommitSha: String?,
        baselineBuildVersion: String?,
        coverageThreshold: Double,
    ): Map<String, Any?> {
        return transaction {

            val baselineBuildId = generateBuildId(
                groupId,
                appId,
                baselineInstanceId,
                baselineCommitSha,
                baselineBuildVersion,
                """
                Provide at least one the following: baselineInstanceId, baselineCommitSha, baselineBuildVersion
                """.trimIndent()
            )

            if (!buildMetricsRepository.buildExists(baselineBuildId)) {
                throw BuildNotFound("Baseline build info not found for $baselineBuildId")
            }

            val buildId = generateBuildId(groupId, appId, instanceId, commitSha, buildVersion)
            if (!buildMetricsRepository.buildExists(buildId)) {
                throw BuildNotFound("Build info not found for $buildId")
            }

            val metrics = buildMetricsRepository.getBuildDiffReport(
                buildId,
                baselineBuildId,
                coverageThreshold
            )

            val baseUrl = metricsServiceUiLinksConfig.baseUrl
            val buildTestingReportPath = metricsServiceUiLinksConfig.buildTestingReportPath
            val buildRisksReportPath = metricsServiceUiLinksConfig.buildChangesReportPath
            val impactedTestsReportPath = metricsServiceUiLinksConfig.impactedTestsReportPath
            mapOf(
                "inputParameters" to mapOf(
                    "groupId" to groupId,
                    "appId" to appId,
                    "instanceId" to instanceId,
                    "commitSha" to commitSha,
                    "buildVersion" to buildVersion,
                    "baselineInstanceId" to baselineInstanceId,
                    "baselineCommitSha" to baselineCommitSha,
                    "baselineBuildVersion" to baselineBuildVersion
                ),
                "inferredValues" to mapOf(
                    "build" to buildId,
                    "baselineBuild" to baselineBuildId,
                ),
                "metrics" to metrics,
                "links" to baseUrl?.run {
                    mapOf(
                        "changes" to buildRisksReportPath?.run {
                            getUriString(
                                baseUrl = baseUrl,
                                path = buildRisksReportPath,
                                queryParams = mapOf(
                                    "build" to buildId,
                                    "baseline_build" to baselineBuildId,
                                )
                            )
                        },
                        "impacted_tests" to impactedTestsReportPath?.run {
                            getUriString(
                                baseUrl = baseUrl,
                                path = this,
                                queryParams = mapOf(
                                    "build" to buildId,
                                    "baseline_build" to baselineBuildId,
                                )
                            )
                        },
                        "build" to buildTestingReportPath?.run {
                            getUriString(
                                baseUrl = baseUrl,
                                path = this,
                                queryParams = mapOf(
                                    "build" to buildId,
                                )
                            )
                        },
                        "baseline_build" to buildTestingReportPath?.run {
                            getUriString(
                                baseUrl = baseUrl,
                                path = this,
                                queryParams = mapOf(
                                    "build" to baselineBuildId,
                                )
                            )
                        },
                        "full_report" to buildTestingReportPath?.run {
                            getUriString(
                                baseUrl = baseUrl,
                                path = this,
                                queryParams = mapOf(
                                    "build" to buildId,
                                    "baseline_build" to baselineBuildId
                                )
                            )
                        }
                    )
                }
            )
        }
    }

    // TODO: discuss with team later — replaces main's getChanges() (/changes slim method-diff API).
    override suspend fun getBuildChanges(
        groupId: String,
        appId: String,
        buildId: String,
        baselineBuildId: String,
        testResults: List<String>,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        changeTypes: List<String>,
        hasImpactedTests: Boolean?,
        methodSignature: String?,
        testDefinitionId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<BuildChangeView> {
        val validatedSortBy = validateBuildChangeSortBy(sortBy)

        if (!buildMetricsRepository.buildExists(baselineBuildId)) {
            throw BuildNotFound("Baseline build info not found for $baselineBuildId")
        }

        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }

        val normalizedChangeTypes = changeTypes.map { it.trim().lowercase() }.filter { it.isNotBlank() }

        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            buildMetricsRepository.getBuildChanges(
                buildId = buildId,
                baselineBuildId = baselineBuildId,
                groupId = groupId,
                appId = appId,
                coverageAppEnvIds = envIds,
                coverageBranches = branches,
                coverageTestResults = testResults,
                coverageTestProjectIds = testProjectIds,
                changeTypes = normalizedChangeTypes,
                hasImpactedTests = hasImpactedTests,
                methodSignature = methodSignature?.takeIf { it.isNotBlank() },
                testDefinitionId = testDefinitionId?.takeIf { it.isNotBlank() },
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            ).map(::mapToBuildChangeView)
        } withTotal {
            buildMetricsRepository.getBuildChangesCount(
                buildId = buildId,
                baselineBuildId = baselineBuildId,
                groupId = groupId,
                appId = appId,
                coverageAppEnvIds = envIds,
                coverageBranches = branches,
                coverageTestResults = testResults,
                coverageTestProjectIds = testProjectIds,
                changeTypes = normalizedChangeTypes,
                hasImpactedTests = hasImpactedTests,
                methodSignature = methodSignature?.takeIf { it.isNotBlank() },
                testDefinitionId = testDefinitionId?.takeIf { it.isNotBlank() },
            )
        }
    }

    override suspend fun getCoverage(
        groupId: String,
        appId: String,
        buildId: String,
        testTags: List<String>,
        testResults: List<String>,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        packageNamePattern: String?,
        classNamePattern: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
        testSessionId: String?,
        testDefinitionId: String?
    ): PagedList<MethodView> {

        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        val packageFilter = packageNamePattern?.takeIf { it.isNotBlank() }
        val classFilter = classNamePattern?.takeIf { it.isNotBlank() }
        val methodCriteria = MethodCriteria(packageName = packageFilter, className = classFilter)

        val sessionSortMapping = mapOf(
            "coverageRatio" to "probes_coverage_ratio",
            "probesCount" to "probes_count",
            "coveredProbes" to "covered_probes",
        )
        val mappedSortBy = sortBy?.let { sessionSortMapping[it] }

        val result = transaction {
            when {
                testDefinitionId != null -> {
                    val resolvedTestSessionId = testSessionId
                        ?: throw IllegalArgumentException("testSessionId is required when testDefinitionId is specified")
                    validateTestSessionBuildForCoverage(resolvedTestSessionId, buildId)

                    return@transaction pagedListOf(
                        page = page ?: 1,
                        pageSize = pageSize ?: metricsConfig.pageSize
                    ) { offset, limit ->
                        testMetricsRepository.getMethodsWithCoverageByTestDefinition(
                            buildId = buildId,
                            testSessionId = resolvedTestSessionId,
                            testDefinitionId = testDefinitionId,
                            packageNamePattern = methodCriteria.packageNamePattern,
                            methodSignaturePattern = methodCriteria.signaturePattern,
                            coverageAppEnvIds = envIds,
                            sortBy = mappedSortBy,
                            sortOrder = sortOrder,
                            offset = offset,
                            limit = limit,
                        ).map(::mapToMethodView)
                    } withTotal {
                        testMetricsRepository.getMethodsWithCoverageByTestDefinitionCount(
                            buildId = buildId,
                            testSessionId = resolvedTestSessionId,
                            testDefinitionId = testDefinitionId,
                            packageNamePattern = methodCriteria.packageNamePattern,
                            methodSignaturePattern = methodCriteria.signaturePattern,
                            coverageAppEnvIds = envIds,
                        )
                    }
                }

                testSessionId != null -> {
                    validateTestSessionBuildForCoverage(testSessionId, buildId)

                    return@transaction pagedListOf(
                        page = page ?: 1,
                        pageSize = pageSize ?: metricsConfig.pageSize
                    ) { offset, limit ->
                        testMetricsRepository.getMethodsWithCoverageByTestSession(
                            buildId = buildId,
                            testSessionId = testSessionId,
                            testTags = testTags,
                            packageNamePattern = methodCriteria.packageNamePattern,
                            methodSignaturePattern = methodCriteria.signaturePattern,
                            coverageAppEnvIds = envIds,
                            sortBy = mappedSortBy,
                            sortOrder = sortOrder,
                            offset = offset,
                            limit = limit,
                        ).map(::mapToMethodView)
                    } withTotal {
                        testMetricsRepository.getMethodsWithCoverageByTestSessionCount(
                            buildId = buildId,
                            testSessionId = testSessionId,
                            testTags = testTags,
                            packageNamePattern = methodCriteria.packageNamePattern,
                            methodSignaturePattern = methodCriteria.signaturePattern,
                            coverageAppEnvIds = envIds,
                        )
                    }
                }

                else -> {
                    val sortingFieldMapping = mapOf(
                        "coverageRatio" to "isolated_probes_coverage_ratio",
                        "probesCount" to "probes_count",
                        "coveredProbes" to "isolated_covered_probes",
                    )
                    val buildMappedSortBy = sortBy?.let { sortingFieldMapping[it] }

                    return@transaction pagedListOf(
                        page = page ?: 1,
                        pageSize = pageSize ?: metricsConfig.pageSize
                    ) { offset, limit ->
                        buildMetricsRepository.getMethodsWithCoverage(
                            buildId = buildId,
                            coverageAppEnvIds = envIds,
                            coverageBranches = branches,
                            coverageTestResults = testResults,
                            coverageTestProjectIds = testProjectIds,
                            packageName = packageFilter,
                            className = classFilter,
                            sortBy = buildMappedSortBy,
                            sortOrder = sortOrder,
                            offset = offset,
                            limit = limit
                        ).map(::mapToMethodView)
                    } withTotal {
                        buildMetricsRepository.getMethodsCount(
                            buildId = buildId,
                            packageNamePattern = packageFilter,
                            classNamePattern = classFilter,
                        )
                    }
                }
            }
        }
        return PagedList(result.page, result.pageSize, result.items, result.total)
    }

    override suspend fun getCoverageByPackage(
        buildId: String,
        testResults: List<String>,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>
    ): List<PackageCoverageView> = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
        buildMetricsRepository.getPackageCoverage(
            buildId = buildId,
            coverageAppEnvIds = envIds,
            coverageBranches = branches,
            coverageTestResults = testResults,
            coverageTestProjectIds = testProjectIds,
        ).map(::mapToPackageCoverageView)
    }

    override suspend fun getCoverageByClass(
        buildId: String,
        packageName: String?,
        testTags: List<String>,
        testResults: List<String>,
        envIds: List<String>,
        branches: List<String>,
        testProjectIds: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
        testSessionId: String?,
        testDefinitionId: String?,
    ): PagedList<ClassCoverageView> = transaction {
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }

        val packageFilter = packageName?.takeIf { it.isNotBlank() }

        val sortingFieldMapping = mapOf(
            "methodsCoverageRatio" to "methods_coverage_ratio",
            "methodsCount" to "methods_count",
            "coveredMethods" to "covered_methods",
            "probesCoverageRatio" to "probes_coverage_ratio",
            "probesCount" to "probes_count",
            "coveredProbes" to "covered_probes",
        )
        val mappedSortBy = sortBy?.let { sortingFieldMapping[it] }

        when {
            testDefinitionId != null -> {
                val resolvedTestSessionId = testSessionId
                    ?: throw IllegalArgumentException("testSessionId is required when testDefinitionId is specified")
                validateTestSessionBuildForCoverage(resolvedTestSessionId, buildId)

                return@transaction pagedListOf(
                    page = page ?: 1,
                    pageSize = pageSize ?: metricsConfig.pageSize
                ) { offset, limit ->
                    testMetricsRepository.getClassCoverageByTestDefinition(
                        buildId = buildId,
                        testSessionId = resolvedTestSessionId,
                        testDefinitionId = testDefinitionId,
                        packageName = packageFilter,
                        coverageAppEnvIds = envIds,
                        sortBy = mappedSortBy,
                        sortOrder = sortOrder,
                        offset = offset,
                        limit = limit,
                    ).map(::mapToClassCoverageView)
                } withTotal {
                    testMetricsRepository.getClassCoverageByTestDefinitionCount(
                        buildId = buildId,
                        testSessionId = resolvedTestSessionId,
                        testDefinitionId = testDefinitionId,
                        packageName = packageFilter,
                        coverageAppEnvIds = envIds,
                    )
                }
            }

            testSessionId != null -> {
                validateTestSessionBuildForCoverage(testSessionId, buildId)

                return@transaction pagedListOf(
                    page = page ?: 1,
                    pageSize = pageSize ?: metricsConfig.pageSize
                ) { offset, limit ->
                    testMetricsRepository.getClassCoverageByTestSession(
                        buildId = buildId,
                        testSessionId = testSessionId,
                        packageName = packageFilter,
                        testTags = testTags,
                        coverageAppEnvIds = envIds,
                        sortBy = mappedSortBy,
                        sortOrder = sortOrder,
                        offset = offset,
                        limit = limit,
                    ).map(::mapToClassCoverageView)
                } withTotal {
                    testMetricsRepository.getClassCoverageByTestSessionCount(
                        buildId = buildId,
                        testSessionId = testSessionId,
                        packageName = packageFilter,
                        testTags = testTags,
                        coverageAppEnvIds = envIds,
                    )
                }
            }

            else -> {
                return@transaction pagedListOf(
                    page = page ?: 1,
                    pageSize = pageSize ?: metricsConfig.pageSize
                ) { offset, limit ->
                    buildMetricsRepository.getClassCoverage(
                        buildId = buildId,
                        packageName = packageFilter,
                        coverageAppEnvIds = envIds,
                        coverageBranches = branches,
                        coverageTestResults = testResults,
                        coverageTestProjectIds = testProjectIds,
                        sortBy = mappedSortBy,
                        sortOrder = sortOrder,
                        offset = offset,
                        limit = limit,
                    ).map(::mapToClassCoverageView)
                } withTotal {
                    buildMetricsRepository.getClassCoverageCount(
                        buildId = buildId,
                        packageName = packageFilter,
                        coverageAppEnvIds = envIds,
                        coverageBranches = branches,
                        coverageTestResults = testResults,
                        coverageTestProjectIds = testProjectIds,
                    )
                }
            }
        }
    }

    override suspend fun getImpactedTests(
        buildId: String,
        baselineBuildId: String,
        testCriteria: TestCriteria,
        methodCriteria: MethodCriteria,
        coverageCriteria: CoverageCriteria,
        impactStatuses: List<TestImpactStatus>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?
    ): PagedList<TestView> {
        val mappedSortBy = validateImpactedTestsSortBy(sortBy)

        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getImpactedTests(
                targetBuildId = buildId,
                baselineBuildId = baselineBuildId,

                testTaskId = testCriteria.testTaskId,
                testTags = testCriteria.testTags,
                testPathPattern = testCriteria.testPath,
                testNamePattern = testCriteria.testName,
                testRunner = testCriteria.testRunner,
                testProjectId = testCriteria.testProjectId,
                testDefinitionId = testCriteria.testDefinitionId,

                packageNamePattern = methodCriteria.packageNamePattern,
                methodSignaturePattern = methodCriteria.signaturePattern,
                excludeMethodSignatures = methodCriteria.excludeMethodSignatures,

                coverageBranches = coverageCriteria.branches,
                coverageAppEnvIds = coverageCriteria.appEnvIds,

                impactStatuses = impactStatuses,

                sortBy = mappedSortBy,
                sortOrder = sortOrder,

                offset = offset,
                limit = limit,
            ).map { data ->
                TestView(
                    testDefinitionId = data["test_definition_id"] as String,
                    testPath = data["test_path"] as String,
                    testName = data["test_name"] as String,
                    testRunner = data["test_runner"] as String?,
                    testTaskIds = data["test_task_ids"] as List<String>?,
                    testProjectId = data["test_project_id"] as String?,
                    tags = data["test_tags"] as List<String>?,
                    metadata = data["test_metadata"] as JsonElement?,
                    impactStatus = (data["impact_status"] as String).let { TestImpactStatus.valueOf(it) },
                    impactedMethods = (data["impacted_methods"] as Number?)?.toInt(),
                )
            }
        } withTotal {
            testMetricsRepository.getImpactedTestsCount(
                targetBuildId = buildId,
                baselineBuildId = baselineBuildId,

                testTaskId = testCriteria.testTaskId,
                testTags = testCriteria.testTags,
                testPathPattern = testCriteria.testPath,
                testNamePattern = testCriteria.testName,
                testRunner = testCriteria.testRunner,
                testProjectId = testCriteria.testProjectId,
                testDefinitionId = testCriteria.testDefinitionId,

                packageNamePattern = methodCriteria.packageNamePattern,
                methodSignaturePattern = methodCriteria.signaturePattern,
                excludeMethodSignatures = methodCriteria.excludeMethodSignatures,

                coverageBranches = coverageCriteria.branches,
                coverageAppEnvIds = coverageCriteria.appEnvIds,

                impactStatuses = impactStatuses,
            )
        }
    }

    override suspend fun getImpactedTestsFilterOptions(
        buildId: String,
        baselineBuildId: String,
        methodCriteria: MethodCriteria,
        coverageCriteria: CoverageCriteria
    ): ImpactedTestsFilterOptionsView = transaction {
        val options = testMetricsRepository.getImpactedTestsFilterOptions(
            targetBuildId = buildId,
            baselineBuildId = baselineBuildId,
            packageNamePattern = methodCriteria.packageNamePattern,
            methodSignaturePattern = methodCriteria.signaturePattern,
            excludeMethodSignatures = methodCriteria.excludeMethodSignatures,
            coverageBranches = coverageCriteria.branches,
            coverageAppEnvIds = coverageCriteria.appEnvIds,
        )
        ImpactedTestsFilterOptionsView(
            testPaths = options["testPaths"].orEmpty(),
            testNames = options["testNames"].orEmpty(),
            testRunners = options["testRunners"].orEmpty(),
            testTags = options["testTags"].orEmpty(),
            testTaskIds = options["testTaskIds"].orEmpty(),
            testProjectIds = options["testProjectIds"].orEmpty(),
        )
    }

    override suspend fun getImpactedMethods(
        buildId: String,
        baselineBuildId: String,
        testCriteria: TestCriteria,
        methodCriteria: MethodCriteria,
        coverageCriteria: CoverageCriteria,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?
    ): PagedList<MethodView> {
        val mappedSortBy = validateImpactedMethodsSortBy(sortBy)

        return pagedListOf(page ?: 1, pageSize ?: metricsConfig.pageSize) { offset, limit ->
            buildMetricsRepository.getImpactedMethods(
                targetBuildId = buildId,
                baselineBuildId = baselineBuildId,

                testTaskId = testCriteria.testTaskId,
                testTags = testCriteria.testTags,
                testPathPattern = testCriteria.testPath,
                testNamePattern = testCriteria.testName,
                testProjectId = testCriteria.testProjectId,

                packageNamePattern = methodCriteria.packageNamePattern,
                methodSignaturePattern = methodCriteria.signaturePattern,
                excludeMethodSignatures = methodCriteria.excludeMethodSignatures,

                coverageBranches = coverageCriteria.branches,
                coverageAppEnvIds = coverageCriteria.appEnvIds,

                sortBy = mappedSortBy,
                sortOrder = sortOrder,

                offset = offset,
                limit = limit
            ).map(::mapToImpactedMethodView)
        }
    }

    private fun mapToBuildDetailView(row: Map<String, Any?>): BuildDetailView = BuildDetailView(
        groupId = row["group_id"] as String,
        appId = row["app_id"] as String,
        buildId = row["build_id"] as String,
        versionId = row["version_id"] as? String,
        buildVersion = row["build_version"] as? String,
        branch = row["branch"] as? String,
        commitSha = row["commit_sha"] as? String,
        commitAuthor = row["commit_author"] as? String,
        commitMessage = row["commit_message"] as? String,
        committedAt = (row["committed_at"] as LocalDateTime?)?.toKotlinLocalDateTime(),
        appEnvIds = (row["app_env_ids"] as List<String>?) ?: emptyList(),
        totalClasses = (row["total_classes"] as? Number)?.toInt() ?: 0,
        totalPackages = (row["total_packages"] as? Number)?.toInt() ?: 0,
        deploymentCount = (row["deployment_count"] as? Number)?.toInt() ?: 0,
        totalMethods = (row["total_methods"] as? Number)?.toInt() ?: 0,
        totalProbes = (row["total_probes"] as? Number)?.toInt() ?: 0,
        validationStatus = (row["validation_status"] as String?),
        agentVersion = (row["agent_version"] as String?),
        agentEnv = (row["agent_env"] as? JsonElement),
        agentParams = (row["agent_params"] as? JsonElement),
    )

    private fun mapToCoverageUnitSlices(
        row: Map<String, Any?>?,
        unit: CoverageUnit,
    ): List<CoverageUnitSliceView> {
        if (row == null) {
            return coverageUnitSlices(0, 0, 0)
        }
        return when (unit) {
            CoverageUnit.PROBES -> coverageUnitSlices(
                total = (row["total_probes"] as? Number)?.toInt() ?: 0,
                isolatedCovered = (row["isolated_covered_probes"] as? Number)?.toInt() ?: 0,
                aggregatedCovered = (row["aggregated_covered_probes"] as? Number)?.toInt() ?: 0,
            )

            CoverageUnit.METHODS -> coverageUnitSlices(
                total = (row["total_methods"] as? Number)?.toInt() ?: 0,
                isolatedCovered = (row["isolated_tested_methods"] as? Number)?.toInt() ?: 0,
                aggregatedCovered = (row["aggregated_tested_methods"] as? Number)?.toInt() ?: 0,
            )
        }
    }

    private fun coverageUnitSlices(
        total: Int,
        isolatedCovered: Int,
        aggregatedCovered: Int,
    ): List<CoverageUnitSliceView> {
        val coveredInOtherBuilds = (aggregatedCovered - isolatedCovered).coerceAtLeast(0)
        val gaps = (total - aggregatedCovered).coerceAtLeast(0)
        return listOf(
            CoverageUnitSliceView(metric = "covered", value = isolatedCovered),
            CoverageUnitSliceView(metric = "covered_in_other_builds", value = coveredInOtherBuilds),
            CoverageUnitSliceView(metric = "gaps", value = gaps),
        )
    }

    private fun mapToPackageCoverageView(row: Map<String, Any?>): PackageCoverageView {
        val methodsCount = (row["methods_count"] as? Number)?.toInt() ?: 0
        val coveredMethods = (row["covered_methods"] as? Number)?.toInt() ?: 0
        val probesCount = (row["probes_count"] as? Number)?.toInt() ?: 0
        val coveredProbes = (row["covered_probes"] as? Number)?.toInt() ?: 0
        val coveredProbesInOtherBuilds =
            (row["aggregated_covered_probes"] as Number).toInt()
        return PackageCoverageView(
            packageName = row["package_name"] as? String ?: "",
            methodsCount = methodsCount,
            coveredMethods = coveredMethods,
            coveredMethodsInOtherBuilds =
                (row["aggregated_covered_methods"] as Number).toInt(),
            missedMethods = (row["missed_methods"] as? Number)?.toInt() ?: 0,
            probesCount = probesCount,
            coveredProbes = coveredProbes,
            coveredProbesInOtherBuilds = coveredProbesInOtherBuilds,
            missedProbes = (row["missed_probes"] as? Number)?.toInt() ?: 0,
            probesCoverageRatio = coverageRatio(coveredProbes, probesCount),
            methodsCoverageRatio = coverageRatio(coveredMethods, methodsCount),
        )
    }

    private fun mapToClassCoverageView(row: Map<String, Any?>): ClassCoverageView {
        val methodsCount = (row["methods_count"] as? Number)?.toInt() ?: 0
        val coveredMethods = (row["covered_methods"] as? Number)?.toInt() ?: 0
        val probesCount = (row["probes_count"] as? Number)?.toInt() ?: 0
        val coveredProbes = (row["covered_probes"] as? Number)?.toInt() ?: 0
        val coveredProbesInOtherBuilds =
            (row["aggregated_covered_probes"] as Number).toInt()
        val fullClassName = row["class_name"] as String
        return ClassCoverageView(
            fullClassName = fullClassName,
            packageName = packageNameFromClassName(fullClassName),
            className = simpleClassName(fullClassName),
            methodsCount = methodsCount,
            coveredMethods = coveredMethods,
            coveredMethodsInOtherBuilds =
                (row["aggregated_covered_methods"] as Number).toInt(),
            missedMethods = (row["missed_methods"] as? Number)?.toInt() ?: 0,
            probesCount = probesCount,
            coveredProbes = coveredProbes,
            coveredProbesInOtherBuilds = coveredProbesInOtherBuilds,
            missedProbes = (row["missed_probes"] as? Number)?.toInt() ?: 0,
            probesCoverageRatio = coverageRatio(coveredProbes, probesCount),
            methodsCoverageRatio = coverageRatio(coveredMethods, methodsCount),
        )
    }

    private fun coverageRatio(covered: Int, total: Int): Double =
        if (total > 0) covered.toDouble() / total else 0.0

    private fun ratioToPercent(value: Any?): Double =
        ((value as? Number)?.toDouble() ?: 0.0) * 100.0

    private fun normalizeTrendSize(size: Int?): Int =
        (size ?: DEFAULT_TREND_SIZE).coerceIn(1, MAX_TREND_SIZE)

    private fun mapToBuildChangeView(resultSet: Map<String, Any?>): BuildChangeView = BuildChangeView(
        signature = resultSet["signature"] as String,
        className = resultSet["class_name"] as String,
        name = resultSet["method_name"] as String,
        params = (resultSet["method_params"] as String).split(",").map(String::trim),
        returnType = resultSet["return_type"] as String,
        changeType = ChangeType.fromString(resultSet["change_type"] as String?),
        probesCount = (resultSet["probes_count"] as Number?)?.toInt(),
        coveredProbes = (resultSet["isolated_covered_probes"] as Number?)?.toInt(),
        coveredProbesInOtherBuilds = (resultSet["aggregated_covered_probes"] as Number?)?.toInt(),
        coverageRatio = (resultSet["isolated_probes_coverage_ratio"] as Number?)?.toDouble(),
        coverageRatioInOtherBuilds = (resultSet["aggregated_probes_coverage_ratio"] as Number?)?.toDouble(),
        missedProbes = (resultSet["isolated_missed_probes"] as Number?)?.toInt(),
        missedProbesInOtherBuilds = (resultSet["aggregated_missed_probes"] as Number?)?.toInt(),
        impactedTests = (resultSet["impacted_tests"] as Number).toInt(),
    )

    private fun mapToImpactedMethodView(resultSet: Map<String, Any?>): MethodView = MethodView(
        signature = resultSet["signature"] as String,
        className = resultSet["class_name"] as String,
        name = resultSet["method_name"] as String,
        params = (resultSet["method_params"] as? String)?.split(",")?.map(String::trim) ?: emptyList(),
        returnType = resultSet["return_type"] as? String ?: "",
        changeType = ChangeType.fromString(resultSet["change_type"] as String?),
        probesCount = (resultSet["probes_count"] as Number?)?.toInt() ?: 0,
        coveredProbes = (resultSet["isolated_covered_probes"] as Number?)?.toInt() ?: 0,
        coveredProbesInOtherBuilds = (resultSet["aggregated_covered_probes"] as Number?)?.toInt() ?: 0,
        coverageRatio = (resultSet["isolated_probes_coverage_ratio"] as Number?)?.toDouble() ?: 0.0,
        coverageRatioInOtherBuilds = (resultSet["aggregated_probes_coverage_ratio"] as Number?)?.toDouble() ?: 0.0,
        impactedTests = (resultSet["impacted_tests"] as Number?)?.toInt(),
    )

    private fun mapToMethodView(resultSet: Map<String, Any?>): MethodView = MethodView(
        methodId = resultSet["method_id"] as? String,
        signature = resultSet["signature"] as String,
        className = resultSet["class_name"] as String,
        name = resultSet["method_name"] as String,
        params = (resultSet["method_params"] as String).split(",").map(String::trim),
        returnType = resultSet["return_type"] as String,
        changeType = ChangeType.fromString(resultSet["change_type"] as String?),
        probesCount = (resultSet["probes_count"] as Number?)?.toInt() ?: 0,
        coveredProbes = (resultSet["isolated_covered_probes"] as Number?)?.toInt() ?: 0,
        coveredProbesInOtherBuilds = (resultSet["aggregated_covered_probes"] as Number?)?.toInt() ?: 0,
        coverageRatio = (resultSet["isolated_probes_coverage_ratio"] as Number?)?.toDouble() ?: 0.0,
        coverageRatioInOtherBuilds = (resultSet["aggregated_probes_coverage_ratio"] as Number?)?.toDouble() ?: 0.0,
        missedProbes = (resultSet["isolated_missed_probes"] as Number?)?.toInt(),
        missedProbesInOtherBuilds = (resultSet["aggregated_missed_probes"] as Number?)?.toInt(),
        impactedTests = (resultSet["impacted_tests"] as Number?)?.toInt(),
    )

    private suspend fun pagedStringList(
        page: Int?,
        pageSize: Int?,
        getItems: suspend (Int, Int) -> List<String>,
        getTotal: suspend () -> Long,
    ): PagedList<String> =
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            getItems(offset, limit)
        } withTotal { getTotal() }

    private fun validateBuildChangeSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        if (normalized.isBlank() || normalized !in BUILD_CHANGE_SORT_FIELDS) {
            throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${BUILD_CHANGE_SORT_FIELDS.joinToString(", ")}"
            )
        }
        normalized
    }

    private fun validateTestSessionSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        if (normalized.isBlank() || normalized !in TEST_SESSION_SORT_FIELDS) {
            throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${TEST_SESSION_SORT_FIELDS.joinToString(", ")}"
            )
        }
        normalized
    }

    private fun validateImpactedTestsSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        IMPACTED_TESTS_SORT_FIELDS[normalized]
            ?: throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${IMPACTED_TESTS_SORT_FIELDS.keys.joinToString(", ")}"
            )
    }

    private fun validateImpactedMethodsSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        IMPACTED_METHODS_SORT_FIELDS[normalized]
            ?: throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${IMPACTED_METHODS_SORT_FIELDS.keys.joinToString(", ")}"
            )
    }

    private suspend fun validateTestSessionBuild(groupId: String, testSessionId: String, buildId: String) {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, buildId)) {
            throw ResourceNotFoundException("Test session $testSessionId is not linked to build $buildId")
        }
        if (!buildMetricsRepository.buildExists(buildId)) {
            throw BuildNotFound("Build info not found for $buildId")
        }
    }

    private suspend fun validateTestSessionBuildForCoverage(testSessionId: String, buildId: String) {
        val groupId = buildId.substringBefore(":")
        validateTestSessionBuild(groupId, testSessionId, buildId)
    }

    // TODO good candidate to be moved to common functions (probably)
    private fun getUriString(baseUrl: String, path: String, queryParams: Map<String, String>): String {
        val uri = URI(baseUrl).resolve(path)
        val queryString = queryParams.entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, StandardCharsets.UTF_8.toString())}"
        }
        return URI("$uri?$queryString").toString()
    }

    private suspend fun refresh(groupId: String, freshAfter: Instant?): Instant? {
        return freshAfter?.let {
            etlService.forceRefresh(groupId, snapshotTimestamp = freshAfter)
        }
    }

    companion object {
        private const val DEFAULT_TREND_SIZE = 100
        private const val MAX_TREND_SIZE = 500
        private val BUILD_CHANGE_SORT_FIELDS = setOf(
            "changeType",
            "coverageRatioInOtherBuilds",
            "impactedTests",
            "aggregatedMissedProbes",
            "signature",
        )
        private val TEST_SESSION_SORT_FIELDS = setOf("sessionStartedAt", "successRate")
        private val IMPACTED_TESTS_SORT_FIELDS = mapOf(
            "testPath" to "test_path",
            "testName" to "test_name",
            "testRunner" to "test_runner",
            "impactedMethods" to "impacted_methods",
        )
        private val IMPACTED_METHODS_SORT_FIELDS = mapOf(
            "signature" to "signature",
            "className" to "class_name",
            "name" to "method_name",
            "impactedTests" to "impacted_tests",
        )
    }
}
