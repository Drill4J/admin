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

import java.time.LocalDateTime

interface ReleaseTrackRepository {
    fun upsert(groupId: String, trackId: String)
    fun insertApps(groupId: String, trackId: String, appIds: Set<String>)
    fun deleteApps(groupId: String, trackId: String)
    fun getList(groupId: String): List<ReleaseTrackRow>
    fun getListLight(groupId: String): List<ReleaseTrackRow>
    fun getApps(groupId: String, trackId: String): List<String>
    fun insertTestProjects(groupId: String, trackId: String, testProjectIds: Set<String>)
    fun deleteTestProjects(groupId: String, trackId: String)
    fun getTestProjects(groupId: String, trackId: String): List<String>
}

data class ReleaseTrackRow(
    val trackId: String,
    val createdAt: LocalDateTime
)
