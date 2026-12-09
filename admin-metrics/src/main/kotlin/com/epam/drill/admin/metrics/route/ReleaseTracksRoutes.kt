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
import com.epam.drill.admin.common.route.Milestones
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.views.MilestoneReportView
import io.ktor.http.*
import io.ktor.resources.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI

@Resource("/overall-report")
class MilestoneOverallReport(val parent: Milestones.MilestoneId)

@Resource("/impact-report")
class MilestoneImpactReport(
    val parent: Milestones.MilestoneId,
    val baselineMilestoneId: String? = null,
)

@Resource("/test-projects")
class MilestoneTestProjects(
    val parent: Milestones.MilestoneId,
    val baselineMilestoneId: String? = null,
    val sortBy: String? = null,
    val sortOrder: SortOrder? = null,
    val page: Int? = null,
    val pageSize: Int? = null,
)

@Resource("/test-types")
class MilestoneTestTypes(val parent: Milestones.MilestoneId) {
    @Resource("/overall-chart")
    class OverallChart(val parent: MilestoneTestTypes)

    @Resource("/impact-chart")
    class ImpactChart(
        val parent: MilestoneTestTypes,
        val baselineMilestoneId: String? = null,
    )
}

@Resource("/apps")
class MilestoneApps(
    val parent: Milestones.MilestoneId,
    val baselineMilestoneId: String? = null,
    val sortBy: String? = null,
    val sortOrder: SortOrder? = null,
    val page: Int? = null,
    val pageSize: Int? = null,
) {
    @Resource("/overall-chart")
    class OverallChart(val parent: MilestoneApps)

    @Resource("/impact-chart")
    class ImpactChart(val parent: MilestoneApps)
}

fun Route.releaseTracksRoutes() {
    getMilestoneOverallReport()
    getMilestoneImpactReport()
    getMilestoneApps()
    getMilestoneAppsOverallChart()
    getMilestoneAppsImpactChart()
    getMilestoneTestTypesOverallChart()
    getMilestoneTestTypesImpactChart()
    getMilestoneTestProjects()
}

fun Route.getMilestoneOverallReport() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneOverallReport> { params ->
        val data = metricsService.getMilestoneOverallReport(
            groupId     = params.parent.groupId,
            trackId     = params.parent.trackId,
            milestoneId = params.parent.milestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneImpactReport() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()
    get<MilestoneImpactReport> { params ->
        val data = metricsService.getMilestoneImpactReport(
            groupId             = params.parent.groupId,
            trackId             = params.parent.trackId,
            milestoneId         = params.parent.milestoneId,
            baselineMilestoneId = params.baselineMilestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneApps() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneApps> { params ->
        val data = metricsService.getMilestoneApps(
            groupId             = params.parent.groupId,
            trackId             = params.parent.trackId,
            milestoneId         = params.parent.milestoneId,
            baselineMilestoneId = params.baselineMilestoneId,
            sortBy              = params.sortBy,
            sortOrder           = params.sortOrder,
            page                = params.page,
            pageSize            = params.pageSize,
        )
        call.respond(HttpStatusCode.OK, PagedDataResponse(data.items, Paging(data.page, data.pageSize, data.total)))
    }
}

fun Route.getMilestoneAppsOverallChart() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneApps.OverallChart> { params ->
        val data = metricsService.getMilestoneAppsOverallChart(
            groupId     = params.parent.parent.groupId,
            trackId     = params.parent.parent.trackId,
            milestoneId = params.parent.parent.milestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneAppsImpactChart() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneApps.ImpactChart> { params ->
        val data = metricsService.getMilestoneAppsImpactChart(
            groupId             = params.parent.parent.groupId,
            trackId             = params.parent.parent.trackId,
            milestoneId         = params.parent.parent.milestoneId,
            baselineMilestoneId = params.parent.baselineMilestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestTypesOverallChart() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneTestTypes.OverallChart> { params ->
        val data = metricsService.getMilestoneTestTypesOverallChart(
            groupId     = params.parent.parent.groupId,
            trackId     = params.parent.parent.trackId,
            milestoneId = params.parent.parent.milestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestTypesImpactChart() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneTestTypes.ImpactChart> { params ->
        val data = metricsService.getMilestoneTestTypesImpactChart(
            groupId             = params.parent.parent.groupId,
            trackId             = params.parent.parent.trackId,
            milestoneId         = params.parent.parent.milestoneId,
            baselineMilestoneId = params.baselineMilestoneId,
        )
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestProjects() {
    val metricsService by closestDI().instance<ReleaseTrackMetricsService>()

    get<MilestoneTestProjects> { params ->
        val data = metricsService.getMilestoneTestProjects(
            groupId             = params.parent.groupId,
            trackId             = params.parent.trackId,
            milestoneId         = params.parent.milestoneId,
            baselineMilestoneId = params.baselineMilestoneId,
            sortBy              = params.sortBy,
            sortOrder           = params.sortOrder,
            page                = params.page,
            pageSize            = params.pageSize,
        )
        call.respond(HttpStatusCode.OK, PagedDataResponse(data.items, Paging(data.page, data.pageSize, data.total)))
    }
}
