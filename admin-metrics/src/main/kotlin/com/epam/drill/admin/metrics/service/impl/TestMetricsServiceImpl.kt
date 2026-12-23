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
import com.epam.drill.admin.metrics.config.MetricsConfig
import com.epam.drill.admin.metrics.config.MetricsDatabaseConfig.transaction
import com.epam.drill.admin.metrics.models.SortOrder
import com.epam.drill.admin.metrics.repository.BuildMetricsRepository
import com.epam.drill.admin.metrics.repository.TestMetricsRepository
import com.epam.drill.admin.metrics.service.TestMetricsService
import com.epam.drill.admin.metrics.views.*
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.LocalDateTime

class TestMetricsServiceImpl(
    private val buildMetricsRepository: BuildMetricsRepository,
    private val testMetricsRepository: TestMetricsRepository,
    private val metricsConfig: MetricsConfig,
) : TestMetricsService {

    override suspend fun getGroupTestSessions(
        groupId: String,
        testProjectIds: List<String>,
        testTaskIds: List<String>,
        createdBys: List<String>,
        results: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestSessionView> = transaction {
        val validatedSortBy = validateTestSessionSortBy(sortBy)
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getGroupTestSessions(
                groupId = groupId,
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
            testMetricsRepository.getGroupTestSessionsCount(
                groupId = groupId,
                testTaskIds = testTaskIds,
                createdBys = createdBys,
                results = results,
                testProjectIds = testProjectIds,
            )
        }
    }

    override suspend fun getTestSessionFilterOptions(
        groupId: String,
        buildId: String?,
        field: String,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<String> = transaction {
        val validatedField = validateTestSessionFilterField(field)
        pagedStringList(page, pageSize, { offset, limit ->
            testMetricsRepository.getTestSessionFilterValues(groupId, buildId, validatedField, query, offset, limit)
        }) {
            testMetricsRepository.getTestSessionFilterValuesCount(groupId, buildId, validatedField, query)
        }
    }

    override suspend fun getTestSessionDetail(
        groupId: String,
        testSessionId: String,
        buildId: String?,
    ): TestSessionDetailView = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val row = testMetricsRepository.getTestSessionDetail(groupId, testSessionId, buildId)
            ?: throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        mapToTestSessionDetailView(row)
    }

    override suspend fun getTestSessionBuilds(
        groupId: String,
        testSessionId: String,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestSessionBuildView> = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getTestSessionBuilds(
                groupId = groupId,
                testSessionId = testSessionId,
                offset = offset,
                limit = limit,
            ).map { row ->
                TestSessionBuildView(
                    appId = row["app_id"] as String,
                    buildId = row["build_id"] as String,
                    buildVersion = row["build_version"] as? String,
                    branch = row["branch"] as? String,
                    coveredProbes = (row["covered_probes"] as? Number)?.toInt() ?: 0,
                    totalProbes = (row["total_probes"] as? Number)?.toInt() ?: 0,
                    coveredMethods = (row["covered_methods"] as? Number)?.toInt() ?: 0,
                    totalMethods = (row["total_methods"] as? Number)?.toInt() ?: 0,
                )
            }
        } withTotal {
            testMetricsRepository.getTestSessionBuildsCount(groupId, testSessionId)
        }
    }

    override suspend fun getTestSessionCoverageSummary(
        groupId: String,
        testSessionId: String,
        buildId: String,
        testDefinitionId: String?,
    ): TestSessionCoverageSummaryView {
        return transaction {
            validateTestSessionBuild(groupId, testSessionId, buildId)
            val row = if (testDefinitionId.isNullOrBlank()) {
                testMetricsRepository.getTestSessionCoverageSummary(buildId, testSessionId)
            } else {
                testMetricsRepository.getTestDefinitionCoverageSummary(buildId, testSessionId, testDefinitionId)
            }
            mapToTestSessionCoverageSummaryView(row)
        }
    }

    override suspend fun getTestSessionDefinitions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestDefinitionView> = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val searchQuery = query?.takeIf { it.isNotBlank() }
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getTestSessionDefinitions(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                query = searchQuery,
                offset = offset,
                limit = limit,
            ).map { row ->
                TestDefinitionView(
                    testDefinitionId = row["test_definition_id"] as String,
                    testName = row["test_name"] as? String,
                    testPath = row["test_path"] as? String,
                    testRunner = row["test_runner"] as? String,
                    testResult = row["test_result"] as String,
                    testLaunches = (row["test_launches"] as? Number)?.toInt() ?: 0,
                    testProjectId = row["test_project_id"] as? String,
                )
            }
        } withTotal {
            testMetricsRepository.getTestSessionDefinitionsCount(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                query = searchQuery,
            )
        }
    }

    override suspend fun getTestLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestLaunchView> = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val validatedSortBy = validateTestLaunchSortBy(sortBy)
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getTestLaunches(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                path = path,
                testNames = testNames,
                testResults = testResults,
                testTags = testTags,
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            ).map { row -> mapToTestLaunchView(row) }
        } withTotal {
            testMetricsRepository.getTestLaunchesCount(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                path = path,
                testNames = testNames,
                testResults = testResults,
                testTags = testTags,
            )
        }
    }

    override suspend fun getTestLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        path: String?,
    ): TestLaunchFilterOptionsView = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val options = testMetricsRepository.getTestLaunchFilterOptions(
            groupId = groupId,
            testSessionId = testSessionId,
            buildId = buildId,
            path = path,
        )
        TestLaunchFilterOptionsView(
            testNames = options.getValue("testNames"),
            testTags = options.getValue("testTags"),
            testResults = options.getValue("testResults"),
        )
    }

    override suspend fun getTestLaunchPage(
        groupId: String,
        testSessionId: String,
        testDefinitionId: String,
        buildId: String?,
        path: String?,
        testNames: List<String>,
        testResults: List<String>,
        testTags: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        pageSize: Int?
    ): TablePageView = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        if (testDefinitionId.isBlank()) {
            throw IllegalArgumentException("testDefinitionId is required")
        }
        val validatedSortBy = validateTestLaunchSortBy(sortBy)
        val rowNumber = testMetricsRepository.getTestLaunchRowNumber(
            groupId = groupId,
            testSessionId = testSessionId,
            buildId = buildId,
            path = path,
            testNames = testNames,
            testResults = testResults,
            testTags = testTags,
            sortBy = validatedSortBy,
            sortOrder = sortOrder,
            testLaunchId = testDefinitionId,
        ) ?: throw ResourceNotFoundException("Test $testDefinitionId was not found")
        TablePageView(page = pageFromRowNumber(rowNumber, pageSize))
    }

    override suspend fun getTestFileLaunches(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        testPaths: List<String>,
        results: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<TestFileLaunchView> = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val validatedSortBy = validateTestFileLaunchSortBy(sortBy)
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            testMetricsRepository.getTestFileLaunches(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                testPaths = testPaths,
                results = results,
                sortBy = validatedSortBy,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
            ).map { row -> mapToTestFileLaunchView(row) }
        } withTotal {
            testMetricsRepository.getTestFileLaunchesCount(
                groupId = groupId,
                testSessionId = testSessionId,
                buildId = buildId,
                testPaths = testPaths,
                results = results,
            )
        }
    }

    override suspend fun getTestFileLaunchFilterOptions(
        groupId: String,
        testSessionId: String,
        buildId: String?,
    ): TestFileLaunchFilterOptionsView = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        val options = testMetricsRepository.getTestFileLaunchFilterOptions(
            groupId = groupId,
            testSessionId = testSessionId,
            buildId = buildId,
        )
        TestFileLaunchFilterOptionsView(
            testPaths = options.getValue("testPaths"),
            results = options.getValue("results"),
        )
    }

    override suspend fun getTestFileLaunchFilterValues(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        query: String?,
        page: Int?,
        pageSize: Int?,
    ): PagedList<String> = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        pagedStringList(page, pageSize, { offset, limit ->
            testMetricsRepository.getTestFileLaunchFilterValues(groupId, testSessionId, query, offset, limit)
        }) {
            testMetricsRepository.getTestFileLaunchFilterValuesCount(groupId, testSessionId, query)
        }
    }

    override suspend fun getTestFileLaunchPage(
        groupId: String,
        testSessionId: String,
        buildId: String?,
        testPaths: List<String>,
        results: List<String>,
        sortBy: String?,
        sortOrder: SortOrder?,
        pageSize: Int?,
        path: String,
    ): TablePageView = transaction {
        if (!testMetricsRepository.testSessionExists(groupId, testSessionId)) {
            throw ResourceNotFoundException("Test session not found for $testSessionId in group $groupId")
        }
        buildId?.takeIf { it.isNotBlank() }?.let {
            if (!testMetricsRepository.testSessionBuildExists(groupId, testSessionId, it)) {
                throw ResourceNotFoundException("Test session $testSessionId is not linked to build $it")
            }
        }
        if (path.isBlank()) {
            throw IllegalArgumentException("path is required")
        }
        val validatedSortBy = validateTestFileLaunchSortBy(sortBy)
        val rowNumber = testMetricsRepository.getTestFileLaunchRowNumber(
            groupId = groupId,
            testSessionId = testSessionId,
            buildId = buildId,
            testPaths = testPaths,
            results = results,
            sortBy = validatedSortBy,
            sortOrder = sortOrder,
            path = path,
        ) ?: throw ResourceNotFoundException("Test file $path was not found")
        TablePageView(page = pageFromRowNumber(rowNumber, pageSize))
    }

    private fun mapToTestSessionDetailView(row: Map<String, Any?>): TestSessionDetailView = TestSessionDetailView(
        testSessionId = row["test_session_id"] as String,
        groupId = row["group_id"] as String,
        appId = row["app_id"] as String,
        buildId = row["build_id"] as String,
        buildVersion = row["build_version"] as? String,
        branch = row["branch"] as? String,
        testTaskId = row["test_task_id"] as String?,
        testProjectId = row["test_project_id"] as? String,
        sessionStartedAt = (row["session_started_at"] as LocalDateTime?)?.toKotlinLocalDateTime(),
        createdBy = row["created_by"] as String?,
        testDefinitions = (row["test_definitions"] as? Number)?.toInt() ?: 0,
        testLaunches = (row["test_launches"] as? Number)?.toInt() ?: 0,
        result = row["result"] as String,
        testDuration = (row["test_duration"] as? Number)?.toLong() ?: 0L,
        testDurationFormatted = row["test_duration_formatted"] as String,
        failed = (row["failed"] as? Number)?.toInt() ?: 0,
        passed = (row["passed"] as? Number)?.toInt() ?: 0,
        skipped = (row["skipped"] as? Number)?.toInt() ?: 0,
        smartSkipped = (row["smart_skipped"] as? Number)?.toInt() ?: 0,
        success = (row["success"] as? Number)?.toInt() ?: 0,
        successRate = (row["success_rate"] as? Number)?.toDouble() ?: 0.0,
        timeSaved = (row["time_saved"] as? Number)?.toLong() ?: 0L,
        timeSavedFormatted = row["time_saved_formatted"] as String,
    )

    private fun mapToTestSessionCoverageSummaryView(row: Map<String, Any?>?): TestSessionCoverageSummaryView {
        val coveredProbes = (row?.get("covered_probes") as? Number)?.toInt() ?: 0
        val missedProbes = (row?.get("missed_probes") as? Number)?.toInt() ?: 0
        val testedMethods = (row?.get("tested_methods") as? Number)?.toInt() ?: 0
        val missedMethods = (row?.get("missed_methods") as? Number)?.toInt() ?: 0
        return TestSessionCoverageSummaryView(
            probes = CoverageUnitSummaryView(
                slices = listOf(
                    CoverageUnitSliceView(metric = "covered", value = coveredProbes),
                    CoverageUnitSliceView(metric = "missed", value = missedProbes),
                ),
            ),
            methods = CoverageUnitSummaryView(
                slices = listOf(
                    CoverageUnitSliceView(metric = "covered", value = testedMethods),
                    CoverageUnitSliceView(metric = "missed", value = missedMethods),
                ),
            ),
        )
    }

    private fun mapToTestLaunchView(row: Map<String, Any?>): TestLaunchView = TestLaunchView(
        testDefinitionId = row["test_definition_id"] as String,
        testName = row["test_name"] as? String,
        testPath = row["test_path"] as? String,
        testRunner = row["test_runner"] as? String,
        testTags = (row["test_tags"] as? List<String>) ?: emptyList(),
        testLaunches = (row["test_launches"] as? Number)?.toInt() ?: 0,
        testDuration = (row["test_duration"] as? Number)?.toLong() ?: 0L,
        testDurationFormatted = row["test_duration_formatted"] as String,
        testResult = row["test_result"] as String,
    )

    private fun mapToTestFileLaunchView(row: Map<String, Any?>): TestFileLaunchView = TestFileLaunchView(
        testPath = row["test_path"] as String,
        testDefinitions = (row["test_definitions"] as? Number)?.toInt() ?: 0,
        testLaunches = (row["test_launches"] as? Number)?.toInt() ?: 0,
        result = row["result"] as String,
        failed = (row["failed"] as? Number)?.toInt() ?: 0,
        passed = (row["passed"] as? Number)?.toInt() ?: 0,
        skipped = (row["skipped"] as? Number)?.toInt() ?: 0,
        smartSkipped = (row["smart_skipped"] as? Number)?.toInt() ?: 0,
        success = (row["success"] as? Number)?.toInt() ?: 0,
        testDuration = (row["test_duration"] as? Number)?.toLong() ?: 0L,
        testDurationFormatted = row["test_duration_formatted"] as String,
        successRate = (row["success_rate"] as? Number)?.toDouble() ?: 0.0,
    )

    private fun pageFromRowNumber(rowNumber: Long, pageSize: Int?): Int {
        val size = pageSize?.takeIf { it > 0 } ?: metricsConfig.pageSize
        return ((rowNumber - 1) / size).toInt() + 1
    }

    private suspend fun pagedStringList(
        page: Int?,
        pageSize: Int?,
        getItems: suspend (Int, Int) -> List<String>,
        getTotal: suspend () -> Long,
    ): PagedList<String> =
        pagedListOf(page = page ?: 1, pageSize = pageSize ?: metricsConfig.pageSize) { offset, limit ->
            getItems(offset, limit)
        } withTotal { getTotal() }

    private fun validateTestSessionFilterField(field: String): String {
        val normalized = field.trim()
        if (normalized.isBlank() || normalized !in TEST_SESSION_FILTER_FIELDS) {
            throw IllegalArgumentException(
                "Invalid field '$field'. Allowed values: ${TEST_SESSION_FILTER_FIELDS.joinToString(", ")}"
            )
        }
        return normalized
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

    private fun validateTestFileLaunchSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        if (normalized.isBlank() || normalized !in TEST_FILE_LAUNCH_SORT_FIELDS) {
            throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${TEST_FILE_LAUNCH_SORT_FIELDS.joinToString(", ")}"
            )
        }
        normalized
    }

    private fun validateTestLaunchSortBy(sortBy: String?): String? = sortBy?.let { requestedSortBy ->
        val normalized = requestedSortBy.trim()
        if (normalized.isBlank() || normalized !in TEST_LAUNCH_SORT_FIELDS) {
            throw IllegalArgumentException(
                "Invalid sortBy '$requestedSortBy'. Allowed values: ${TEST_LAUNCH_SORT_FIELDS.joinToString(", ")}"
            )
        }
        normalized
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

    companion object {
        private val TEST_SESSION_SORT_FIELDS = setOf("sessionStartedAt", "successRate")
        private val TEST_SESSION_FILTER_FIELDS = setOf("testTaskIds", "createdBys", "results", "testProjectIds")
        private val TEST_FILE_LAUNCH_SORT_FIELDS = setOf(
            "testDefinitions",
            "testLaunches",
            "passed",
            "failed",
            "skipped",
            "smartSkipped",
            "testDuration",
            "successRate",
        )
        private val TEST_LAUNCH_SORT_FIELDS = setOf("testLaunches", "testDuration")
    }
}
