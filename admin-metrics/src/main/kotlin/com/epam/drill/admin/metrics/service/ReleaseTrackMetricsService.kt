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

import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.views.AppSizeImpactChartView
import com.epam.drill.admin.metrics.views.AppSizeOverallChartView
import com.epam.drill.admin.metrics.views.MilestoneAppView
import com.epam.drill.admin.metrics.views.MilestoneReportView
import com.epam.drill.admin.metrics.views.MilestoneTestProjectView
import com.epam.drill.admin.metrics.views.PagedList
import com.epam.drill.admin.metrics.views.TestTypesChartView

interface ReleaseTrackMetricsService {
    suspend fun getMilestoneOverallReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): MilestoneReportView

    suspend fun getMilestoneImpactReport(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): MilestoneReportView

    suspend fun getMilestoneApps(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<MilestoneAppView>

    suspend fun getMilestoneTestProjects(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<MilestoneTestProjectView>

    suspend fun getMilestoneAppsOverallChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): List<AppSizeOverallChartView>

    suspend fun getMilestoneAppsImpactChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): List<AppSizeImpactChartView>

    suspend fun getMilestoneTestTypesOverallChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): TestTypesChartView

    suspend fun getMilestoneTestTypesImpactChart(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): TestTypesChartView
}
