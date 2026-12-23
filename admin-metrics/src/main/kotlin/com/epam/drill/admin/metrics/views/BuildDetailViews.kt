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
package com.epam.drill.admin.metrics.views

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class BuildDetailView(
    val groupId: String,
    val appId: String,
    val buildId: String,
    val versionId: String?,
    val buildVersion: String?,
    val branch: String?,
    val commitSha: String?,
    val commitAuthor: String?,
    val commitMessage: String?,
    val committedAt: LocalDateTime?,
    val appEnvIds: List<String>,
    val totalClasses: Int,
    val totalPackages: Int,
    val deploymentCount: Int,
    val totalMethods: Int,
    val totalProbes: Int,
    val validationStatus: String?,
    val agentVersion: String?,
    val agentEnv: JsonElement?,
    val agentParams: JsonElement?,
)

@Serializable
data class CoverageUnitSliceView(
    val metric: String,
    val value: Int,
)

@Serializable
data class CoverageUnitSummaryView(
    val slices: List<CoverageUnitSliceView>,
)

@Serializable
data class ChangesSummaryView(
    val modifiedMethods: Int,
    val newMethods: Int,
    val deletedMethods: Int,
    val impactedTests: Int,
    val impactedMethods: Int,
)

@Serializable
data class SimilarBuildView(
    val buildId: String,
    val versionId: String?,
    val buildVersion: String?,
    val branch: String?,
    val identityRatio: Double,
    val changesDescription: String,
)

@Serializable
data class BuildTestSessionStatsView(
    val sessionCount: Int,
    val testRunCount: Int,
)
