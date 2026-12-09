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

import com.epam.drill.admin.metrics.models.SortOrder

interface MilestoneMetricsRepository {

    suspend fun getMilestoneOverallReport(groupId: String, trackId: String, milestoneId: String): Map<String, Any?>?

    suspend fun getMilestoneImpactReport(
        groupId: String, trackId: String, milestoneId: String, baselineMilestoneId: String,
    ): Map<String, Any?>?

    suspend fun getMilestoneApps(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>>

    suspend fun getMilestoneAppsCount(groupId: String, trackId: String, milestoneId: String): Long

    suspend fun getMilestoneTestProjects(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
        sortBy: String?,
        sortOrder: SortOrder?,
        offset: Int?,
        limit: Int?,
    ): List<Map<String, Any?>>

    suspend fun getMilestoneTestProjectsCount(groupId: String, trackId: String, milestoneId: String): Long

    suspend fun getMilestoneCoverage(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): Map<String, Any?>?

    suspend fun getMilestoneTestTypesCoverage(
        groupId: String,
        trackId: String,
        milestoneId: String,
        baselineMilestoneId: String?,
    ): List<Map<String, Any?>>
}
