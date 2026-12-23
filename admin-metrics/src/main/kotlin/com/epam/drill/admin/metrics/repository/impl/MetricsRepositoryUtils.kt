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
package com.epam.drill.admin.metrics.repository.impl

import com.epam.drill.admin.metrics.config.executeUpdate
import org.jetbrains.exposed.sql.Transaction

internal fun totalAsLong(value: Any?): Long =
    when (value) {
        is Long -> value
        is Number -> value.toLong()
        else -> 0L
    }

internal fun Transaction.deleteBuildMethodTestDefinitionCoverage(
    groupId: String,
    appId: String?,
    buildId: String?,
    testProjectId: String?,
    testSessionId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.build_method_test_definition_coverage WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
        appendOptional(" AND test_project_id = ?", testProjectId)
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteBuildMethodTestSessionCoverage(
    groupId: String,
    appId: String?,
    buildId: String?,
    testProjectId: String?,
    testSessionId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.build_method_test_session_coverage WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
        appendOptional(" AND test_project_id = ?", testProjectId)
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteBuildMethodCoverage(
    groupId: String,
    appId: String?,
    buildId: String?,
    testProjectId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.build_method_coverage WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
        appendOptional(" AND test_project_id = ?", testProjectId)
    }
}

internal fun Transaction.deleteBuildCoverage(
    groupId: String,
    appId: String?,
    buildId: String?,
    testProjectId: String?,
    testSessionId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.build_coverage WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
        appendOptional(" AND test_project_id = ?", testProjectId)
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteMethodCoverage(
    groupId: String,
    appId: String?,
    testProjectId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.method_daily_coverage WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND test_project_id = ?", testProjectId)
    }
}

internal fun Transaction.deleteTestToCodeMapping(
    groupId: String,
    appId: String?,
    testProjectId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.test_to_code_mapping WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND test_project_id = ?", testProjectId)
    }
}

internal fun Transaction.deleteTestSessionBuilds(
    groupId: String,
    appId: String?,
    buildId: String?,
    testProjectId: String?,
    testSessionId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.test_session_builds WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
        appendOptional(
            " AND test_session_id IN (SELECT test_session_id FROM metrics.test_sessions WHERE test_project_id = ?)",
            testProjectId
        )
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteBuildMethods(
    groupId: String,
    appId: String?,
    buildId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.build_methods WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
    }
}

internal fun Transaction.deleteBuilds(
    groupId: String,
    appId: String?,
    buildId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.builds WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
        appendOptional(" AND build_id = ?", buildId)
    }
}

internal fun Transaction.deleteMethods(
    groupId: String,
    appId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.methods WHERE group_id = ?", groupId)
        appendOptional(" AND app_id = ?", appId)
    }
}

internal fun Transaction.deleteTestSessions(
    groupId: String,
    testProjectId: String?,
    testSessionId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.test_sessions WHERE group_id = ?", groupId)
        appendOptional(" AND test_project_id = ?", testProjectId)
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteTestLaunches(
    groupId: String,
    testProjectId: String?,
    testSessionId: String?
) {
    executeUpdate {
        append("DELETE FROM metrics.test_launches WHERE group_id = ?", groupId)
        appendOptional(" AND test_project_id = ?", testProjectId)
        appendOptional(" AND test_session_id = ?", testSessionId)
    }
}

internal fun Transaction.deleteTestDefinitions(
    groupId: String,
    testProjectId: String?,
) {
    executeUpdate {
        append("DELETE FROM metrics.test_definitions WHERE group_id = ?", groupId)
        appendOptional(" AND test_project_id = ?", testProjectId)
    }
}
