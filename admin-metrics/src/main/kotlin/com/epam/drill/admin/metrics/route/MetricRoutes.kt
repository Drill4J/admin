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
package com.epam.drill.admin.metrics.route

import com.epam.drill.admin.metrics.models.BaselineBuild
import com.epam.drill.admin.metrics.models.Build
import com.epam.drill.admin.metrics.models.CoverageCriteria
import com.epam.drill.admin.metrics.models.MethodCriteria
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.models.TestCriteria
import com.epam.drill.admin.common.config.ApiResponse
import com.epam.drill.admin.common.config.PagedDataResponse
import com.epam.drill.admin.common.config.Paging
import com.epam.drill.admin.common.service.parseBuildId
import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.service.AppsMetricsService
import com.epam.drill.admin.metrics.service.TestMetricsService
import com.epam.drill.admin.metrics.views.MethodView
import com.epam.drill.admin.metrics.views.PagedList
import com.epam.drill.admin.metrics.views.TestImpactStatus
import com.epam.drill.admin.metrics.views.TestView
import io.ktor.http.*
import io.ktor.resources.*
import io.ktor.server.request.receive
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import mu.KotlinLogging
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI

private val logger = KotlinLogging.logger {}

@Resource("/metrics")
class Metrics(
    val freshAfter: Long? = null
) {
    @Resource("/groups")
    class Groups(
        val parent: Metrics,
    )

    @Resource("/applications")
    class Applications(
        val parent: Metrics,

        val groupId: String? = null,
    )

    @Resource("/test-sessions")
    class TestSessions(
        val parent: Metrics,

        val groupId: String,
        val testTaskIds: List<String> = emptyList(),
        val createdBys: List<String> = emptyList(),
        val results: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,

        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/test-sessions/filter-options")
    class TestSessionFilterOptions(
        val parent: Metrics = Metrics(),

        val groupId: String,
        val buildId: String? = null,
        val field: String,
        val query: String? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/test-sessions/{testSessionId}")
    class TestSessionById(
        val parent: Metrics = Metrics(),
        val testSessionId: String,
        val groupId: String,
        val buildId: String? = null,
    ) {
        @Resource("coverage-summary")
        class CoverageSummary(
            val parent: TestSessionById,
            val buildId: String,
            val testDefinitionId: String? = null,
        )

        @Resource("definitions")
        class Definitions(
            val parent: TestSessionById,
            val buildId: String? = null,
            val query: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("launches")
        class Launches(
            val parent: TestSessionById,
            val buildId: String? = null,
            val path: String? = null,
            val testNames: List<String> = emptyList(),
            val testResults: List<String> = emptyList(),
            val testTags: List<String> = emptyList(),
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        ) {
            @Resource("filter-options")
            class FilterOptions(
                val parent: Launches,
            )

            @Resource("page")
            class Page(
                val parent: Launches,
                val launchId: String,
            )
        }

        @Resource("file-launches")
        class FileLaunches(
            val parent: TestSessionById,
            val buildId: String? = null,
            val testPaths: List<String> = emptyList(),
            val results: List<String> = emptyList(),
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        ) {
            @Resource("page")
            class Page(
                val parent: FileLaunches,
                val path: String,
            )
        }

        @Resource("file-launches/filter-options")
        class FileLaunchFilterOptions(
            val parent: TestSessionById,
            val buildId: String? = null,
            val query: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("builds")
        class Builds(
            val parent: TestSessionById,
            val page: Int? = null,
            val pageSize: Int? = null,
        )
    }

    @Resource("/builds")
    class Builds(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val branches: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val commitSha: String? = null,
        val buildVersion: String? = null,

        val sortBy: BuildSortField? = null,
        val sortOrder: SortOrder? = null,

        val page: Int? = null,
        val pageSize: Int? = null
    )

    @Resource("/builds/{buildId}")
    class BuildById(
        val parent: Metrics = Metrics(),
        val buildId: String,
    ) {
        @Resource("coverage-by-probes")
        class CoverageByProbes(
            val parent: BuildById,
            val baselineBuildId: String? = null,
            val envIds: List<String> = emptyList(),
            val branches: List<String> = emptyList(),
            val testResults: List<String> = emptyList(),
            val testProjectIds: List<String> = emptyList(),
        )

        @Resource("coverage-by-methods")
        class CoverageByMethods(
            val parent: BuildById,
            val baselineBuildId: String? = null,
            val envIds: List<String> = emptyList(),
            val branches: List<String> = emptyList(),
            val testResults: List<String> = emptyList(),
            val testProjectIds: List<String> = emptyList(),
        )

        @Resource("changes-summary")
        class ChangesSummary(
            val parent: BuildById,
            val baselineBuildId: String,
        )

        @Resource("similar-builds")
        class SimilarBuilds(
            val parent: BuildById,
        )

        @Resource("test-session-stats")
        class TestSessionStats(
            val parent: BuildById,
        )

        @Resource("test-sessions")
        class TestSessions(
            val parent: BuildById,
            val groupId: String,
            val testTaskIds: List<String> = emptyList(),
            val createdBys: List<String> = emptyList(),
            val results: List<String> = emptyList(),
            val testProjectIds: List<String> = emptyList(),
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )
    }

    @Resource("/apps/branches")
    class AppBranches(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val query: String? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/apps/env-ids")
    class AppEnvIds(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val query: String? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/apps/test-tags")
    class AppTestTags(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val query: String? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/apps/trends/coverage")
    class AppCoverageTrends(
        val parent: Metrics = Metrics(),

        val groupId: String,
        val appId: String,
        val branches: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val testResults: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val size: Int? = null,
    )

    @Resource("/apps/trends/changes")
    class AppChangesTrends(
        val parent: Metrics = Metrics(),

        val groupId: String,
        val appId: String,
        val baselineBuildId: String? = null,
        val branches: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val testResults: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val size: Int? = null,
    )

    @Resource("/coverage-treemap")
    class CoverageTreemap(
        val parent: Metrics,

        val buildId: String,
        val testTags: List<String> = emptyList(),
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val packageNamePattern: String? = null,
        val classNamePattern: String? = null,
        val rootId: String? = null,
        val testSessionId: String? = null,
        val testDefinitionId: String? = null,
        val includeOtherBuilds: Boolean = true,
    )

    @Resource("/changes-coverage-treemap")
    class ChangesCoverageTreemap(
        val parent: Metrics,

        val buildId: String,
        val baselineBuildId: String,
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val packageNamePattern: String? = null,
        val classNamePattern: String? = null,
        val rootId: String? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
        val includeDeleted: Boolean? = null,
        val includeEqual: Boolean? = null,
        val includeOtherBuilds: Boolean = true,
    )

    @Resource("/build-diff-report")
    class BuildDiffReport(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val instanceId: String? = null,
        val commitSha: String? = null,
        val buildVersion: String? = null,
        val baselineInstanceId: String? = null,
        val baselineCommitSha: String? = null,
        val baselineBuildVersion: String? = null,
        val coverageThreshold: Double = 0.0,
    )

    // TODO: discuss with team later — main's slim /changes (method diff only; no coverage / impactedTests)
    // was dropped in favor of /build-changes. Commented stub kept for reference; do not re-enable without discussion.
    // @Resource("/changes")
    // class Changes(
    //     val parent: Metrics,
    //     val groupId: String,
    //     val appId: String,
    //     val instanceId: String? = null,
    //     val commitSha: String? = null,
    //     val buildVersion: String? = null,
    //     val baselineInstanceId: String? = null,
    //     val baselineCommitSha: String? = null,
    //     val baselineBuildVersion: String? = null,
    //     val includeDeleted: Boolean? = null,
    //     val includeEqual: Boolean? = null,
    //     val page: Int? = null,
    //     val pageSize: Int? = null,
    // )

    @Resource("/build-changes")
    class BuildChanges(
        val parent: Metrics,

        val groupId: String,
        val appId: String,
        val instanceId: String? = null,
        val commitSha: String? = null,
        val buildVersion: String? = null,
        val baselineInstanceId: String? = null,
        val baselineCommitSha: String? = null,
        val baselineBuildVersion: String? = null,
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val changeTypes: List<String> = emptyList(),
        val hasImpactedTests: Boolean? = null,
        val methodSignature: String? = null,
        val testDefinitionId: String? = null,
        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/coverage")
    class Coverage(
        val parent: Metrics,

        val buildId: String? = null,
        val groupId: String? = null,
        val appId: String? = null,
        val instanceId: String? = null,
        val commitSha: String? = null,
        val buildVersion: String? = null,
        val testTags: List<String> = emptyList(),
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val packageName: String? = null,
        val className: String? = null,

        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,

        val page: Int? = null,
        val pageSize: Int? = null,

        val testSessionId: String? = null,
        val testDefinitionId: String? = null,
    )

    @Resource("/coverage/by-package")
    class CoverageByPackage(
        val parent: Metrics,

        val buildId: String,
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
    )

    @Resource("/coverage/by-class")
    class CoverageByClass(
        val parent: Metrics,

        val buildId: String,
        val packageName: String? = null,
        val testTags: List<String> = emptyList(),
        val testResults: List<String> = emptyList(),
        val envIds: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
        val testProjectIds: List<String> = emptyList(),
        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
        val testSessionId: String? = null,
        val testDefinitionId: String? = null,
    )

    @Resource("/impacted-tests")
    @Serializable
    class ImpactedTests(
        val parent: Metrics = Metrics(),

        val groupId: String,
        val appId: String,
        val instanceId: String? = null,
        val commitSha: String? = null,
        val buildVersion: String? = null,

        val baselineInstanceId: String? = null,
        val baselineCommitSha: String? = null,
        val baselineBuildVersion: String? = null,

        val packageName: String? = null,
        val className: String? = null,
        val methodName: String? = null,
        val methodSignature: String? = null,
        @Deprecated("Use packageName instead")
        val packageNamePattern: String? = null,
        @Deprecated("Use className instead")
        val classNamePattern: String? = null,

        val excludeMethodSignatures: List<String> = emptyList(),

        val testTag: String? = null,
        val testPath: String? = null,
        val testName: String? = null,
        val testRunner: String? = null,
        val testTaskId: String? = null,
        val testDefinitionId: String? = null,
        val testProjectId: String? = null,

        val coverageBranches: List<String> = emptyList(),
        val coverageAppEnvIds: List<String> = emptyList(),

        val impactStatuses: List<TestImpactStatus> = listOf(TestImpactStatus.IMPACTED),

        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,

        val page: Int? = null,
        val pageSize: Int? = null,
    )

    @Resource("/impacted-methods")
    @Serializable
    class ImpactedMethods(
        val parent: Metrics = Metrics(),

        val groupId: String,
        val appId: String,
        val instanceId: String? = null,
        val commitSha: String? = null,
        val buildVersion: String? = null,

        val baselineInstanceId: String? = null,
        val baselineCommitSha: String? = null,
        val baselineBuildVersion: String? = null,

        val packageName: String? = null,
        val className: String? = null,
        val methodName: String? = null,

        val testTag: String? = null,
        val testPath: String? = null,
        val testName: String? = null,
        val testTaskId: String? = null,
        val testProjectId: String? = null,

        // TODO: discuss with team — accepted on resource but not passed into service/CoverageCriteria (same on main)
        val onlyBaselineBuildTestsEnabled: Boolean = false,
        val coverageBranches: List<String> = emptyList(),
        val coverageAppEnvIds: List<String> = emptyList(),
        // TODO: discuss with team — accepted on resource but not passed into service/CoverageCriteria (same on main)
        val coveragePeriodDays: Int? = null,

        val sortBy: String? = null,
        val sortOrder: SortOrder? = null,

        val page: Int? = null,
        val pageSize: Int? = null,
    )
}

fun Route.legacyMetricsRoutes() {
    getLegacyGroups()
    getLegacyApplications()
    getLegacyAppBranches()
    getLegacyAppEnvIds()
    getLegacyAppTestTags()
    getLegacyAppCoverageTrends()
    getLegacyAppChangesTrends()
    getLegacyTestSessions()
    getLegacyBuildTestSessions()
    getLegacyTestSessionFilterOptions()
    getLegacyTestSessionById()
    getLegacyTestSessionBuilds()
    getLegacyTestSessionCoverageSummary()
    getLegacyTestSessionDefinitions()
    getLegacyTestLaunches()
    getLegacyTestLaunchFilterOptions()
    getLegacyTestLaunchPage()
    getLegacyTestFileLaunches()
    getLegacyTestFileLaunchFilterOptions()
    getLegacyTestFileLaunchPage()
    getLegacyBuilds()
    getLegacyBuildById()
    getLegacyBuildCoverageByProbes()
    getLegacyBuildCoverageByMethods()
    getLegacyBuildChangesSummary()
    getLegacySimilarBuilds()
    getLegacyBuildTestSessionStats()
    getLegacyBuildDiffReport()
    getLegacyCoverageTreemap()
    getLegacyChangesCoverageTreemap()
    getLegacyBuildChanges()
    getLegacyCoverage()
    getLegacyCoverageByPackage()
    getLegacyCoverageByClass()
    postLegacyImpactedTests()
    getLegacyImpactedMethods()
    postLegacyImpactedMethods()
}

fun Route.getLegacyGroups() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.Groups> {
        val data = metricsService.getGroups()
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyApplications() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.Applications> { params ->
        val data = metricsService.getApplications(
            groupId = params.groupId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyAppBranches() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.AppBranches> { params ->
        val data = metricsService.getAppBranches(
            groupId = params.groupId,
            appId = params.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getLegacyAppEnvIds() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.AppEnvIds> { params ->
        val data = metricsService.getAppEnvIds(
            groupId = params.groupId,
            appId = params.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getLegacyAppTestTags() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.AppTestTags> { params ->
        val data = metricsService.getAppTestTags(
            groupId = params.groupId,
            appId = params.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getLegacyAppCoverageTrends() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.AppCoverageTrends> { params ->
        val data = metricsService.getAppCoverageTrends(
            groupId = params.groupId,
            appId = params.appId,
            branches = params.branches,
            envIds = params.envIds,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
            size = params.size,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyAppChangesTrends() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.AppChangesTrends> { params ->
        val data = metricsService.getAppChangesTrends(
            groupId = params.groupId,
            appId = params.appId,
            baselineBuildId = params.baselineBuildId.orEmpty(),
            branches = params.branches,
            envIds = params.envIds,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
            size = params.size,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestSessions() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessions> { params ->
        val data = metricsService.getGroupTestSessions(
            groupId = params.groupId,
            testTaskIds = params.testTaskIds,
            createdBys = params.createdBys,
            results = params.results,
            testProjectIds = params.testProjectIds,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data.items,
                Paging(data.page, data.pageSize, data.total)
            )
        )
    }
}

fun Route.getLegacyBuildTestSessions() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.TestSessions> { params ->
        val data = metricsService.getBuildTestSessions(
            groupId = params.groupId,
            buildId = params.parent.buildId,
            testTaskIds = params.testTaskIds,
            createdBys = params.createdBys,
            results = params.results,
            testProjectIds = params.testProjectIds,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data.items,
                Paging(data.page, data.pageSize, data.total)
            )
        )
    }
}

fun Route.getLegacyTestSessionFilterOptions() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionFilterOptions> { params ->
        val data = metricsService.getTestSessionFilterOptions(
            groupId = params.groupId,
            buildId = params.buildId,
            field = params.field,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getLegacyTestSessionById() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById> { params ->
        val data = metricsService.getTestSessionDetail(
            groupId = params.groupId,
            testSessionId = params.testSessionId,
            buildId = params.buildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestSessionBuilds() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.Builds> { params ->
        val data = metricsService.getTestSessionBuilds(
            groupId = params.parent.groupId,
            testSessionId = params.parent.testSessionId,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(
                    page = data.page,
                    pageSize = data.pageSize,
                    total = data.total,
                ),
            )
        )
    }
}

fun Route.getLegacyTestSessionCoverageSummary() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.CoverageSummary> { params ->
        val data = metricsService.getTestSessionCoverageSummary(
            groupId = params.parent.groupId,
            testSessionId = params.parent.testSessionId,
            buildId = params.buildId,
            testDefinitionId = params.testDefinitionId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestSessionDefinitions() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.Definitions> { params ->
        val data = metricsService.getTestSessionDefinitions(
            groupId = params.parent.groupId,
            testSessionId = params.parent.testSessionId,
            buildId = params.buildId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(
                    page = data.page,
                    pageSize = data.pageSize,
                    total = data.total,
                ),
            )
        )
    }
}

fun Route.getLegacyTestLaunches() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.Launches> { params ->
        val data = metricsService.getTestLaunches(
            groupId = params.parent.groupId,
            testSessionId = params.parent.testSessionId,
            buildId = params.buildId,
            path = params.path,
            testNames = params.testNames,
            testResults = params.testResults,
            testTags = params.testTags,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(
                    page = data.page,
                    pageSize = data.pageSize,
                    total = data.total,
                ),
            )
        )
    }
}

fun Route.getLegacyTestFileLaunches() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.FileLaunches> { params ->
        val data = metricsService.getTestFileLaunches(
            groupId = params.parent.groupId,
            testSessionId = params.parent.testSessionId,
            buildId = params.buildId,
            testPaths = params.testPaths,
            results = params.results,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(
                    page = data.page,
                    pageSize = data.pageSize,
                    total = data.total,
                ),
            )
        )
    }
}

fun Route.getLegacyTestLaunchFilterOptions() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.Launches.FilterOptions> { params ->
        val launches = params.parent
        val session = launches.parent
        val data = metricsService.getTestLaunchFilterOptions(
            groupId = session.groupId,
            testSessionId = session.testSessionId,
            buildId = launches.buildId,
            path = launches.path,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestLaunchPage() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.Launches.Page> { params ->
        val launches = params.parent
        val session = launches.parent
        val data = metricsService.getTestLaunchPage(
            groupId = session.groupId,
            testSessionId = session.testSessionId,
            buildId = launches.buildId,
            path = launches.path,
            testNames = launches.testNames,
            testResults = launches.testResults,
            testTags = launches.testTags,
            sortBy = launches.sortBy,
            sortOrder = launches.sortOrder,
            pageSize = launches.pageSize,
            testDefinitionId = params.launchId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestFileLaunchFilterOptions() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.FileLaunchFilterOptions> { params ->
        val session = params.parent
        if (params.page != null || params.query != null || params.pageSize != null) {
            val data = metricsService.getTestFileLaunchFilterValues(
                groupId = session.groupId,
                testSessionId = session.testSessionId,
                buildId = params.buildId,
                query = params.query,
                page = params.page,
                pageSize = params.pageSize,
            )
            this.call.respondPagedStrings(data)
            return@get
        }
        val data = metricsService.getTestFileLaunchFilterOptions(
            groupId = session.groupId,
            testSessionId = session.testSessionId,
            buildId = params.buildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyTestFileLaunchPage() {
    val metricsService by closestDI().instance<TestMetricsService>()

    get<Metrics.TestSessionById.FileLaunches.Page> { params ->
        val files = params.parent
        val session = files.parent
        val data = metricsService.getTestFileLaunchPage(
            groupId = session.groupId,
            testSessionId = session.testSessionId,
            buildId = files.buildId,
            testPaths = files.testPaths,
            results = files.results,
            sortBy = files.sortBy,
            sortOrder = files.sortOrder,
            pageSize = files.pageSize,
            path = params.path,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyBuilds() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.Builds> { params ->
        val data = metricsService.getBuilds(
            groupId = params.groupId,
            appId = params.appId,
            branches = params.branches,
            envIds = params.envIds,
            commitSha = params.commitSha,
            buildVersion = params.buildVersion,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

fun Route.getLegacyBuildById() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById> { params ->
        val data = metricsService.getBuildDetail(params.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyBuildCoverageByProbes() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.CoverageByProbes> { params ->
        val data = metricsService.getBuildCoverageByProbes(
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
            envIds = params.envIds,
            branches = params.branches,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyBuildCoverageByMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.CoverageByMethods> { params ->
        val data = metricsService.getBuildCoverageByMethods(
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
            envIds = params.envIds,
            branches = params.branches,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyBuildChangesSummary() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.ChangesSummary> { params ->
        val data = metricsService.getChangesSummary(
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacySimilarBuilds() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.SimilarBuilds> { params ->
        val data = metricsService.getSimilarBuilds(params.parent.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyBuildTestSessionStats() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildById.TestSessionStats> { params ->
        val data = metricsService.getBuildTestSessionStats(params.parent.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyCoverageTreemap() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.CoverageTreemap> { params ->
        val treemap = metricsService.getCoverageTreemap(
            buildId = params.buildId,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
            testResults = params.testResults,
            testTags = params.testTags,
            packageNamePattern = params.packageNamePattern,
            classNamePattern = params.classNamePattern,
            rootId = params.rootId,
            testSessionId = params.testSessionId,
            testDefinitionId = params.testDefinitionId,
            includeOtherBuilds = params.includeOtherBuilds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(treemap))
    }
}

fun Route.getLegacyChangesCoverageTreemap() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.ChangesCoverageTreemap> { params ->
        val treemap = metricsService.getChangesCoverageTreemap(
            buildId = params.buildId,
            baselineBuildId = params.baselineBuildId,
            envIds = params.envIds,
            branches = params.branches,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
            packageNamePattern = params.packageNamePattern,
            classNamePattern = params.classNamePattern,
            rootId = params.rootId,
            includeDeleted = params.includeDeleted,
            includeEqual = params.includeEqual,
            includeOtherBuilds = params.includeOtherBuilds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(treemap))
    }
}

fun Route.getLegacyBuildDiffReport() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildDiffReport> { params ->
        val report = metricsService.getBuildDiffReport(
            groupId = params.groupId,
            appId = params.appId,
            instanceId = params.instanceId,
            commitSha = params.commitSha,
            buildVersion = params.buildVersion,
            baselineInstanceId = params.baselineInstanceId,
            baselineCommitSha = params.baselineCommitSha,
            baselineBuildVersion = params.baselineBuildVersion,
            coverageThreshold = params.coverageThreshold,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(report))
    }
}

// TODO: discuss with team later — replaces main's getChanges() (/changes); see commented Metrics.Changes stub above.
fun Route.getLegacyBuildChanges() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.BuildChanges> { params ->
        val buildId = Build(
            groupId = params.groupId,
            appId = params.appId,
            instanceId = params.instanceId,
            commitSha = params.commitSha,
            buildVersion = params.buildVersion
        ).id

        val baselineBuildId = BaselineBuild(
            groupId = params.groupId,
            appId = params.appId,
            baselineInstanceId = params.baselineInstanceId,
            baselineCommitSha = params.baselineCommitSha,
            baselineBuildVersion = params.baselineBuildVersion
        ).id

        val data = metricsService.getBuildChanges(
            groupId = params.groupId,
            appId = params.appId,
            buildId = buildId,
            baselineBuildId = baselineBuildId,
            testResults = params.testResults,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
            changeTypes = params.changeTypes,
            hasImpactedTests = params.hasImpactedTests,
            methodSignature = params.methodSignature,
            testDefinitionId = params.testDefinitionId,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

fun Route.getLegacyCoverage() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.Coverage> { params ->
        val groupId = params.groupId
            ?: parseBuildId(
                params.buildId
                    ?: throw IllegalArgumentException("buildId or groupId is required")
            ).groupId

        val appId = params.appId
            ?: parseBuildId(
                params.buildId
                    ?: throw IllegalArgumentException("buildId or appId is required")
            ).appId

        val buildId = params.buildId ?: Build(
            groupId = groupId,
            appId = appId,
            instanceId = params.instanceId,
            commitSha = params.commitSha,
            buildVersion = params.buildVersion
        ).id

        val data = metricsService.getCoverage(
            groupId = groupId,
            appId = appId,
            buildId = buildId,
            testTags = params.testTags,
            testResults = params.testResults,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
            packageNamePattern = params.packageName,
            classNamePattern = params.className,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
            testSessionId = params.testSessionId,
            testDefinitionId = params.testDefinitionId,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

fun Route.getLegacyCoverageByPackage() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.CoverageByPackage> { params ->
        val data = metricsService.getCoverageByPackage(
            buildId = params.buildId,
            testResults = params.testResults,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getLegacyCoverageByClass() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.CoverageByClass> { params ->
        val data = metricsService.getCoverageByClass(
            buildId = params.buildId,
            packageName = params.packageName,
            testTags = params.testTags,
            testResults = params.testResults,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
            sortBy = params.sortBy,
            sortOrder = params.sortOrder,
            page = params.page,
            pageSize = params.pageSize,
            testSessionId = params.testSessionId,
            testDefinitionId = params.testDefinitionId,
        )
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

fun Route.postLegacyImpactedTests() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    post("metrics/impacted-tests") {
        val data = getImpactedTests(call.receive(), metricsService)
        call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }

    post("metrics/impacted-tests/filter-options") {
        val params = call.receive<Metrics.ImpactedTests>()
        val buildId = Build(
            groupId = params.groupId,
            appId = params.appId,
            instanceId = params.instanceId,
            commitSha = params.commitSha,
            buildVersion = params.buildVersion
        ).id
        val baselineBuildId = BaselineBuild(
            groupId = params.groupId,
            appId = params.appId,
            baselineInstanceId = params.baselineInstanceId,
            baselineCommitSha = params.baselineCommitSha,
            baselineBuildVersion = params.baselineBuildVersion
        ).id

        val data = metricsService.getImpactedTestsFilterOptions(
            buildId = buildId,
            baselineBuildId = baselineBuildId,
            methodCriteria = MethodCriteria(
                packageName = params.packageName ?: params.packageNamePattern,
                className = params.className ?: params.classNamePattern,
                methodName = params.methodName,
                methodSignature = params.methodSignature,
                excludeMethodSignatures = params.excludeMethodSignatures
            ),
            coverageCriteria = CoverageCriteria(
                branches = params.coverageBranches,
                appEnvIds = params.coverageAppEnvIds,
            ),
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

private suspend fun getImpactedTests(
    params: Metrics.ImpactedTests,
    service: AppsMetricsService
): PagedList<TestView> {
    val buildId = Build(
        params.groupId,
        params.appId,
        params.instanceId,
        params.commitSha,
        params.buildVersion
    ).id
    val baselineBuildId = BaselineBuild(
        params.groupId,
        params.appId,
        params.baselineInstanceId,
        params.baselineCommitSha,
        params.baselineBuildVersion
    ).id
    return service.getImpactedTests(
        buildId = buildId,
        baselineBuildId = baselineBuildId,
        testCriteria = TestCriteria(
            testTags = listOfNotNull(params.testTag),
            testPath = params.testPath,
            testName = params.testName,
            testRunner = params.testRunner,
            testTaskId = params.testTaskId,
            testDefinitionId = params.testDefinitionId,
            testProjectId = params.testProjectId,
        ),
        methodCriteria = MethodCriteria(
            packageName = params.packageName ?: params.packageNamePattern,
            className = params.className ?: params.classNamePattern,
            methodName = params.methodName,
            methodSignature = params.methodSignature,
            excludeMethodSignatures = params.excludeMethodSignatures
        ),
        coverageCriteria = CoverageCriteria(
            branches = params.coverageBranches,
            appEnvIds = params.coverageAppEnvIds,
        ),
        impactStatuses = params.impactStatuses,
        sortBy = params.sortBy,
        sortOrder = params.sortOrder,
        page = params.page,
        pageSize = params.pageSize,
    )
}

fun Route.getLegacyImpactedMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Metrics.ImpactedMethods> { params ->
        val data = getImpactedMethods(params, metricsService)
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

fun Route.postLegacyImpactedMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    post("metrics/impacted-methods") {
        val data = getImpactedMethods(call.receive(), metricsService)
        this.call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }
}

private suspend fun getImpactedMethods(
    params: Metrics.ImpactedMethods,
    metricsService: AppsMetricsService
): PagedList<MethodView> {
    val buildId = Build(
        params.groupId,
        params.appId,
        params.instanceId,
        params.commitSha,
        params.buildVersion
    ).id
    val baselineBuildId = BaselineBuild(
        params.groupId,
        params.appId,
        params.baselineInstanceId,
        params.baselineCommitSha,
        params.baselineBuildVersion
    ).id
    return metricsService.getImpactedMethods(
        buildId = buildId,
        baselineBuildId = baselineBuildId,
        testCriteria = TestCriteria(
            testTags = listOfNotNull(params.testTag),
            testPath = params.testPath,
            testName = params.testName,
            testTaskId = params.testTaskId,
            testProjectId = params.testProjectId,
        ),
        methodCriteria = MethodCriteria(
            packageName = params.packageName,
            className = params.className,
            methodName = params.methodName,
        ),
        coverageCriteria = CoverageCriteria(
            branches = params.coverageBranches,
            appEnvIds = params.coverageAppEnvIds,
        ),
        sortBy = params.sortBy,
        sortOrder = params.sortOrder,
        page = params.page,
        pageSize = params.pageSize,
    )
}
