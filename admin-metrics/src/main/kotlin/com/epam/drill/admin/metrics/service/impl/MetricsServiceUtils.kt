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

import com.epam.drill.admin.metrics.views.TestSessionView
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.LocalDateTime

internal fun mapToTestSessionView(row: Map<String, Any?>): TestSessionView = TestSessionView(
    testSessionId = row["test_session_id"] as String,
    groupId = row["group_id"] as String,
    appId = row["app_id"] as? String,
    buildId = row["build_id"] as? String,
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
