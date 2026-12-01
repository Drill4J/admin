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
import com.epam.drill.admin.common.route.Groups
import com.epam.drill.admin.metrics.service.MetricsService
import com.epam.drill.admin.metrics.views.AppReportView
import com.epam.drill.admin.metrics.views.ImpactGateMetrics
import com.epam.drill.admin.metrics.views.OverallGateMetrics
import com.epam.drill.admin.metrics.views.PagedList
import io.ktor.http.*
import io.ktor.resources.*
import io.ktor.server.application.ApplicationCall
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI

@Resource("/apps")
class Apps(val parent: Groups.GroupId) {

    @Resource("/{appId}")
    class AppId(
        val parent: Apps,
        val appId: String
    ) {
        val groupId = parent.parent.groupId

        @Resource("/branches")
        class AppBranches(
            val parent: AppId,
            val query: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("/env-ids")
        class AppEnvIds(
            val parent: AppId,
            val query: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("/test-tags")
        class AppTestTags(
            val parent: AppId,
            val query: String? = null,
            val page: Int? = null,
            val pageSize: Int? = null,
        )

        @Resource("/coverage-trends")
        class AppCoverageTrends(
            val parent: AppId,
            val branches: List<String> = emptyList(),
            val envIds: List<String> = emptyList(),
            val testResults: List<String> = emptyList(),
            val testProjectIds: List<String> = emptyList(),
            val size: Int? = null,
        )

        @Resource("/changes-trends")
        class AppChangesTrends(
            val parent: AppId,
            val baselineBuildId: String? = null,
            val branches: List<String> = emptyList(),
            val envIds: List<String> = emptyList(),
            val testResults: List<String> = emptyList(),
            val testProjectIds: List<String> = emptyList(),
            val size: Int? = null,
        )

        @Resource("/overall-report")
        class OverallReport(val parent: AppId)

        @Resource("/impact-report")
        class ImpactReport(val parent: AppId)
    }
}

fun Route.appsRoutes() {
    getApps()
    getAppBranches()
    getAppEnvIds()
    getAppTestTags()
    getAppCoverageTrends()
    getAppChangesTrends()
    getAppOverallReport()
    getAppImpactReport()
    buildsRoutes()
}

fun Route.getApps() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps> { params ->
        val data = metricsService.getApplications(
            groupId = params.parent.groupId,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getAppBranches() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps.AppId.AppBranches> { params ->
        val data = metricsService.getAppBranches(
            groupId = params.parent.parent.parent.groupId,
            appId = params.parent.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getAppEnvIds() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps.AppId.AppEnvIds> { params ->
        val data = metricsService.getAppEnvIds(
            groupId = params.parent.parent.parent.groupId,
            appId = params.parent.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getAppTestTags() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps.AppId.AppTestTags> { params ->
        val data = metricsService.getAppTestTags(
            groupId = params.parent.parent.parent.groupId,
            appId = params.parent.appId,
            query = params.query,
            page = params.page,
            pageSize = params.pageSize,
        )
        this.call.respondPagedStrings(data)
    }
}

fun Route.getAppCoverageTrends() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps.AppId.AppCoverageTrends> { params ->
        val data = metricsService.getAppCoverageTrends(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            branches = params.branches,
            envIds = params.envIds,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
            size = params.size,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getAppChangesTrends() {
    val metricsService by closestDI().instance<MetricsService>()

    get<Apps.AppId.AppChangesTrends> { params ->
        check(params.baselineBuildId != null) { "baselineBuildId parameter is required" }
        val data = metricsService.getAppChangesTrends(
            groupId = params.parent.groupId,
            appId = params.parent.appId,
            baselineBuildId = params.baselineBuildId,
            branches = params.branches,
            envIds = params.envIds,
            testResults = params.testResults,
            testProjectIds = params.testProjectIds,
            size = params.size,
        )
        this.call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getAppOverallReport() {
    get<Apps.AppId.OverallReport> { _ ->
        val data: AppReportView<OverallGateMetrics> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getAppImpactReport() {
    get<Apps.AppId.ImpactReport> { _ ->
        val data: AppReportView<ImpactGateMetrics> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

suspend fun ApplicationCall.respondPagedStrings(data: PagedList<String>) {
    respond(
        HttpStatusCode.OK,
        PagedDataResponse(
            data = data.items,
            paging = Paging(
                page = data.page,
                pageSize = data.pageSize,
                total = data.total,
            ),
        ),
    )
}
