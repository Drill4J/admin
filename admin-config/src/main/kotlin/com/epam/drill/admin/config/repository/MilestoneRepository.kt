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
package com.epam.drill.admin.config.repository

import com.epam.drill.admin.config.model.MilestoneAppInput
import java.time.LocalDateTime

interface MilestoneRepository {
    fun getList(groupId: String, trackId: String): List<MilestoneRow>
    fun getTrackAppIds(groupId: String, trackId: String): Set<String>
    fun upsertMilestone(groupId: String, trackId: String, milestoneId: String)
    fun deleteApps(groupId: String, trackId: String, milestoneId: String)
    fun insertApps(groupId: String, trackId: String, milestoneId: String, apps: List<MilestoneAppInput>)
    fun deleteTestProjects(groupId: String, trackId: String, milestoneId: String)
    fun insertTestProjects(groupId: String, trackId: String, milestoneId: String, testProjectIds: List<String>)
    suspend fun exists(groupId: String, trackId: String, milestoneId: String): Boolean
    suspend fun getPreviousMilestoneId(groupId: String, trackId: String, milestoneId: String): String?
}

data class MilestoneRow(
    val milestoneId: String,
    val createdAt: LocalDateTime
)
