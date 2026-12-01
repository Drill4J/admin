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
import com.epam.drill.admin.common.route.Milestones
import com.epam.drill.admin.metrics.views.AppReportView
import com.epam.drill.admin.metrics.views.AppSizeCoverageView
import com.epam.drill.admin.metrics.views.ImpactGateMetrics
import com.epam.drill.admin.metrics.views.MilestoneAppView
import com.epam.drill.admin.metrics.views.MilestoneReportView
import com.epam.drill.admin.metrics.views.MilestoneTestProjectView
import com.epam.drill.admin.metrics.views.OverallGateMetrics
import com.epam.drill.admin.metrics.views.TestTypeCoverageView
import io.ktor.http.*
import io.ktor.resources.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

@Resource("/overall-report")
class MilestoneOverallReport(val parent: Milestones.MilestoneId)

@Resource("/impact-report")
class MilestoneImpactReport(val parent: Milestones.MilestoneId)

@Resource("/test-projects")
class MilestoneTestProjects(val parent: Milestones.MilestoneId)

@Resource("/test-types")
class MilestoneTestTypes(val parent: Milestones.MilestoneId) {
    @Resource("/overall-chart")
    class OverallChart(val parent: MilestoneTestTypes)

    @Resource("/impact-chart")
    class ImpactChart(val parent: MilestoneTestTypes)
}

@Resource("/apps")
class MilestoneApps(val parent: Milestones.MilestoneId) {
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
    get<MilestoneOverallReport> { _ ->
        val data: MilestoneReportView<OverallGateMetrics> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneImpactReport() {
    get<MilestoneImpactReport> { _ ->
        val data: MilestoneReportView<ImpactGateMetrics> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneApps() {
    get<MilestoneApps> { _ ->
        val data: List<MilestoneAppView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneAppsOverallChart() {
    get<MilestoneApps.OverallChart> { _ ->
        val data: List<AppSizeCoverageView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneAppsImpactChart() {
    get<MilestoneApps.ImpactChart> { _ ->
        val data: List<AppSizeCoverageView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestTypesOverallChart() {
    get<MilestoneTestTypes.OverallChart> { _ ->
        val data: List<TestTypeCoverageView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestTypesImpactChart() {
    get<MilestoneTestTypes.ImpactChart> { _ ->
        val data: List<TestTypeCoverageView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}

fun Route.getMilestoneTestProjects() {
    get<MilestoneTestProjects> { _ ->
        val data: List<MilestoneTestProjectView> = TODO("Not yet implemented")
        call.respond(HttpStatusCode.OK, ApiResponse(data))
    }
}
