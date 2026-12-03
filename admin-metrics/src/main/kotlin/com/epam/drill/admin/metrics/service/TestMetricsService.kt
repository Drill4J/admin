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
import com.epam.drill.admin.metrics.views.*

interface TestMetricsService {
    suspend fun getGroupTestSessions(
        groupId: String,
        testProjectIds: List<String> = emptyList(),
        testTaskIds: List<String> = emptyList(),
        createdBys: List<String> = emptyList(),
        results: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestSessionView>

    suspend fun getTestSessionFilterOptions(
        groupId: String,
        buildId: String?,
        field: String,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<String>

    suspend fun getTestSessionDetail(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
    ): TestSessionDetailView

    suspend fun getTestSessionBuilds(
        groupId: String,
        testSessionId: String,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestSessionBuildView>

    suspend fun getTestSessionCoverageSummary(
        groupId: String,
        testSessionId: String,
        buildId: String,
        testDefinitionId: String? = null,
    ): TestSessionCoverageSummaryView

    suspend fun getTestSessionDefinitions(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestDefinitionView>

    suspend fun getTestLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        path: String? = null,
        testNames: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testTags: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestLaunchView>

    suspend fun getTestLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        path: String? = null,
    ): TestLaunchFilterOptionsView

    suspend fun getTestLaunchPage(
        groupId: String,
        testSessionId: String,
        testDefinitionId: String,
        buildId: String? = null,
        path: String? = null,
        testNames: List<String> = emptyList(),
        testResults: List<String> = emptyList(),
        testTags: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        pageSize: Int? = null,
    ): TablePageView

    suspend fun getTestFileLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        testPaths: List<String> = emptyList(),
        results: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<TestFileLaunchView>

    suspend fun getTestFileLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
    ): TestFileLaunchFilterOptionsView

    suspend fun getTestFileLaunchFilterValues(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        query: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): PagedList<String>

    suspend fun getTestFileLaunchPage(
        groupId: String,
        testSessionId: String,
        buildId: String? = null,
        testPaths: List<String> = emptyList(),
        results: List<String> = emptyList(),
        sortBy: String? = null,
        sortOrder: SortOrder? = null,
        pageSize: Int? = null,
        path: String,
    ): TablePageView
}
