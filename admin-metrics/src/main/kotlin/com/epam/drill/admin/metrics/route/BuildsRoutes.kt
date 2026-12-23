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

import com.epam.drill.admin.common.config.ApiResponse
import com.epam.drill.admin.common.config.PagedDataResponse
import com.epam.drill.admin.common.config.Paging
import com.epam.drill.admin.metrics.models.BuildSortField
import com.epam.drill.admin.metrics.models.CoverageCriteria
import com.epam.drill.admin.metrics.models.MethodCriteria
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.models.TestCriteria
import com.epam.drill.admin.metrics.route.Apps.AppId
import com.epam.drill.admin.metrics.service.AppsMetricsService
import com.epam.drill.admin.metrics.views.MethodView
import com.epam.drill.admin.metrics.views.PagedList
import com.epam.drill.admin.metrics.views.TestImpactStatus
import com.epam.drill.admin.metrics.views.TestView
import io.ktor.http.*
import io.ktor.resources.*
import io.ktor.server.request.receive
import io.ktor.server.resources.*
import io.ktor.server.resources.post
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI

@Resource("/builds")
class Builds(val parent: AppId) {
    val groupId: String = parent.parent.parent.groupId
    val appId: String = parent.appId

    @Resource("")
    class List(
        val parent: Builds,
        val branches: kotlin.collections.List<String> = emptyList(),
        val envIds: kotlin.collections.List<String> = emptyList(),
        val commitSha: String? = null,
        val buildVersion: String? = null,
        val sortBy: BuildSortField? = null,
        val sortOrder: SortOrder? = null,
        val page: Int? = null,
        val pageSize: Int? = null
    )

    @Resource("/{buildId}")
    class BuildId(
        val parent: Builds,
        val buildId: String
    ) {
        val groupId = parent.groupId
        val appId = parent.appId

        @Resource("/coverage-by-probes")
        class CoverageByProbes(
            val parent: BuildId,
            val baselineBuildId: String? = null,
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testResults: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
        )

        @Resource("/coverage-by-methods")
        class CoverageByMethods(
            val parent: BuildId,
            val baselineBuildId: String? = null,
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testResults: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
        )

        @Resource("/similar-builds")
        class SimilarBuilds(val parent: BuildId)

        @Resource("/test-sessions/summary")
        class TestSessionSummary(val parent: BuildId)

        @Resource("/test-sessions")
        class TestSessions(
            val parent: BuildId,
            val testTaskIds: kotlin.collections.List<String> = emptyList(),
            val createdBys: kotlin.collections.List<String> = emptyList(),
            val results: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("/coverage-chart")
        class CoverageChart(
            val parent: BuildId,
            val testTags: kotlin.collections.List<String> = emptyList(),
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val packageNamePattern: String? = null,
            val classNamePattern: String? = null,
            val rootId: String? = null,
            val testSessionId: String? = null,
            val testDefinitionId: String? = null,
            val includeOtherBuilds: Boolean = true,
        )

        @Resource("/changes/summary")
        class ChangesSummary(
            val parent: BuildId,
            val baselineBuildId: String,
        )

        @Resource("/changes/chart")
        class ChangesChart(
            val parent: BuildId,
            val baselineBuildId: String,
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val packageNamePattern: String? = null,
            val classNamePattern: String? = null,
            val rootId: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
            val includeDeleted: Boolean? = null,
            val includeEqual: Boolean? = null,
            val includeOtherBuilds: Boolean = true,
        )

        @Resource("/changes")
        class Changes(
            val parent: BuildId,
            val baselineBuildId: String? = null,
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val changeTypes: kotlin.collections.List<String> = emptyList(),
            val hasImpactedTests: Boolean? = null,
            val methodSignature: String? = null,
            val testDefinitionId: String? = null,
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("/methods")
        class Methods(
            val parent: BuildId,
            val testTags: kotlin.collections.List<String> = emptyList(),
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val packageName: String? = null,
            val className: String? = null,
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
            val testSessionId: String? = null,
            val testDefinitionId: String? = null,
        )

        @Resource("/packages")
        class CoverageByPackage(
            val parent: BuildId,
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
        )

        @Resource("/classes")
        class CoverageByClass(
            val parent: BuildId,
            val packageName: String? = null,
            val testTags: kotlin.collections.List<String> = emptyList(),
            val testResults: kotlin.collections.List<String> = emptyList(),
            val envIds: kotlin.collections.List<String> = emptyList(),
            val branches: kotlin.collections.List<String> = emptyList(),
            val testProjectIds: kotlin.collections.List<String> = emptyList(),
            val sortBy: String? = null,
            val sortOrder: SortOrder? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
            val testSessionId: String? = null,
            val testDefinitionId: String? = null,
        )

        @Resource("/test-types")
        class TestTypes(val parent: BuildId) {
            @Resource("/overall-chart")
            class OverallChart(val parent: TestTypes)

            @Resource("/impact-chart")
            class ImpactChart(
                val parent: TestTypes,
                val baselineBuildId: String? = null,
            )
        }

        @Resource("/overall-report")
        class OverallReport(
            val parent: BuildId,
        )

        @Resource("/impact-report")
        class ImpactReport(
            val parent: BuildId,
            val baselineBuildId: String,
        )
    }
}

@Serializable
sealed class ImpactedTestFilters(
    val packageName: String? = null,
    val className: String? = null,
    val methodName: String? = null,
    val methodSignature: String? = null,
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

@Resource("/impacted-tests")
@Serializable
class ImpactedTests(
    val parent: Builds.BuildId,
    val baselineBuildId: String? = null,
) : ImpactedTestFilters() {
    @Resource("/filter-options")
    class FilterOptions(val parent: ImpactedTests)
}

@Resource("/impacted-methods")
@Serializable
class ImpactedMethods(
    val parent: Builds.BuildId,
    val baselineBuildId: String? = null,
) : ImpactedTestFilters()

@Serializable
class ImpactedTestFiltersBody : ImpactedTestFilters()

fun Route.buildsRoutes() {
    getBuildTestSessions()
    getBuilds()
    getBuildById()
    getBuildCoverageByProbes()
    getBuildCoverageByMethods()
    getBuildChangesSummary()
    getSimilarBuilds()
    getBuildTestSessionStats()
    getCoverageTreemap()
    getChangesCoverageTreemap()
    getBuildChanges()
    getCoverage()
    getCoverageByPackage()
    getCoverageByClass()
    getBuildTestTypesOverallChart()
    getBuildTestTypesImpactChart()
    postImpactedTests()
    getImpactedMethods()
    postImpactedMethods()
    getBuildOverallReport()
    getBuildImpactReport()
}

fun Route.getBuildTestSessions() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.TestSessions> { params ->
        val data = metricsService.getBuildTestSessions(
            groupId = params.parent.groupId,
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

fun Route.getBuilds() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.List> { params ->
        val data = metricsService.getBuilds(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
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

fun Route.getBuildById() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId> { params ->
        val data = metricsService.getBuildDetail(params.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getBuildCoverageByProbes() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.CoverageByProbes> { params ->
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

fun Route.getBuildCoverageByMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.CoverageByMethods> { params ->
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

fun Route.getBuildChangesSummary() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.ChangesSummary> { params ->
        val data = metricsService.getChangesSummary(
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getSimilarBuilds() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.SimilarBuilds> { params ->
        val data = metricsService.getSimilarBuilds(params.parent.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getBuildTestSessionStats() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.TestSessionSummary> { params ->
        val data = metricsService.getBuildTestSessionStats(params.parent.buildId)
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getCoverageTreemap() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.CoverageChart> { params ->
        val treemap = metricsService.getCoverageTreemap(
            buildId = params.parent.buildId,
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

fun Route.getChangesCoverageTreemap() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.ChangesChart> { params ->
        val treemap = metricsService.getChangesCoverageTreemap(
            buildId = params.parent.buildId,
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

// TODO: discuss with team later — replaces main's getChanges() (/changes slim method-diff API).
fun Route.getBuildChanges() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.Changes> { params ->
        check(params.baselineBuildId != null) { "baselineBuildId is required" }
        val data = metricsService.getBuildChanges(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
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

fun Route.getCoverage() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.Methods> { params ->
        val data = metricsService.getCoverage(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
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

fun Route.getCoverageByPackage() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.CoverageByPackage> { params ->
        val data = metricsService.getCoverageByPackage(
            buildId = params.parent.buildId,
            testResults = params.testResults,
            envIds = params.envIds,
            branches = params.branches,
            testProjectIds = params.testProjectIds,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getCoverageByClass() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.CoverageByClass> { params ->
        val data = metricsService.getCoverageByClass(
            buildId = params.parent.buildId,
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

fun Route.getBuildTestTypesOverallChart() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.TestTypes.OverallChart> { params ->
        val data = metricsService.getBuildTestTypesOverallChart(
            buildId = params.parent.parent.buildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getBuildTestTypesImpactChart() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<Builds.BuildId.TestTypes.ImpactChart> { params ->
        val data = metricsService.getBuildTestTypesImpactChart(
            buildId = params.parent.parent.buildId,
            baselineBuildId = params.baselineBuildId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.postImpactedTests() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    post<ImpactedTests> { params ->
        val filters = call.receive<ImpactedTestFiltersBody>()
        val data = getImpactedTests(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
            filters = filters,
            service = metricsService
        )
        call.respond(
            HttpStatusCode.OK,
            PagedDataResponse(
                data = data.items,
                paging = Paging(data.page, data.pageSize, data.total),
            )
        )
    }

    post<ImpactedTests.FilterOptions> { params ->
        val filters = call.receive<ImpactedTestFiltersBody>()
        check(params.parent.baselineBuildId != null) { "baselineBuildId is required" }
        val data = metricsService.getImpactedTestsFilterOptions(
            buildId = params.parent.parent.buildId,
            baselineBuildId = params.parent.baselineBuildId,
            methodCriteria = MethodCriteria(
                packageName = filters.packageName,
                className = filters.className,
                methodName = filters.methodName,
                methodSignature = filters.methodSignature,
                excludeMethodSignatures = filters.excludeMethodSignatures
            ),
            coverageCriteria = CoverageCriteria(
                branches = filters.coverageBranches,
                appEnvIds = filters.coverageAppEnvIds,
            ),
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

private suspend fun getImpactedTests(
    groupId: String,
    appId: String,
    buildId: String,
    baselineBuildId: String?,
    filters: ImpactedTestFilters,
    service: AppsMetricsService
): PagedList<TestView> {
    check(baselineBuildId != null) { "baselineBuildId is required" }
    return service.getImpactedTests(
        buildId = buildId,
        baselineBuildId = baselineBuildId,
        testCriteria = TestCriteria(
            testTags = listOfNotNull(filters.testTag),
            testPath = filters.testPath,
            testName = filters.testName,
            testRunner = filters.testRunner,
            testTaskId = filters.testTaskId,
            testDefinitionId = filters.testDefinitionId,
            testProjectId = filters.testProjectId,
        ),
        methodCriteria = MethodCriteria(
            packageName = filters.packageName,
            className = filters.className,
            methodName = filters.methodName,
            methodSignature = filters.methodSignature,
            excludeMethodSignatures = filters.excludeMethodSignatures
        ),
        coverageCriteria = CoverageCriteria(
            branches = filters.coverageBranches,
            appEnvIds = filters.coverageAppEnvIds,
        ),
        impactStatuses = filters.impactStatuses,
        sortBy = filters.sortBy,
        sortOrder = filters.sortOrder,
        page = filters.page,
        pageSize = filters.pageSize,
    )
}

fun Route.getImpactedMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    get<ImpactedMethods> { params ->
        val data = getImpactedMethods(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
            filters = params,
            service = metricsService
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

fun Route.postImpactedMethods() {
    val metricsService by closestDI().instance<AppsMetricsService>()

    post<ImpactedMethods> { params ->
        val filters = call.receive<ImpactedTestFiltersBody>()
        val data = getImpactedMethods(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
            filters = filters,
            service = metricsService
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

private suspend fun getImpactedMethods(
    groupId: String,
    appId: String,
    buildId: String,
    baselineBuildId: String?,
    filters: ImpactedTestFilters,
    service: AppsMetricsService
): PagedList<MethodView> {
    check(baselineBuildId != null) { "baselineBuildId is required" }
    return service.getImpactedMethods(
        buildId = buildId,
        baselineBuildId = baselineBuildId,
        testCriteria = TestCriteria(
            testTags = listOfNotNull(filters.testTag),
            testPath = filters.testPath,
            testName = filters.testName,
            testTaskId = filters.testTaskId,
            testProjectId = filters.testProjectId,
        ),
        methodCriteria = MethodCriteria(
            packageName = filters.packageName,
            className = filters.className,
            methodName = filters.methodName,
        ),
        coverageCriteria = CoverageCriteria(
            branches = filters.coverageBranches,
            appEnvIds = filters.coverageAppEnvIds,
        ),
        sortBy = filters.sortBy,
        sortOrder = filters.sortOrder,
        page = filters.page,
        pageSize = filters.pageSize,
    )
}

fun Route.getBuildOverallReport() {
    val metricsService by closestDI().instance<AppsMetricsService>()
    get<Builds.BuildId.OverallReport> { params ->
        val data = metricsService.getBuildOverallReport(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getBuildImpactReport() {
    val metricsService by closestDI().instance<AppsMetricsService>()
    get<Builds.BuildId.ImpactReport> { params ->
        val data = metricsService.getBuildImpactReport(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            buildId = params.parent.buildId,
            baselineBuildId = params.baselineBuildId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}
