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
package com.epam.drill.admin.config.service.impl

import com.epam.drill.admin.config.ConfigDatabaseConfig.transaction
import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.MilestoneLatestView
import com.epam.drill.admin.config.model.MilestoneListItem
import com.epam.drill.admin.config.model.MilestonePayload
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.model.ReleaseTrackView
import com.epam.drill.admin.config.model.TestProjectPayload
import com.epam.drill.admin.config.model.TestProjectView
import com.epam.drill.admin.config.repository.AppQualityGateRepository
import com.epam.drill.admin.config.repository.MilestoneRepository
import com.epam.drill.admin.config.repository.MilestoneQualityGateRepository
import com.epam.drill.admin.config.repository.ReleaseTrackRepository
import com.epam.drill.admin.config.repository.TestProjectRepository
import com.epam.drill.admin.config.service.ConfigService
import kotlinx.datetime.toKotlinLocalDateTime

class ConfigServiceImpl(
    private val releaseTrackRepository: ReleaseTrackRepository,
    private val milestoneRepository: MilestoneRepository,
    private val milestoneQualityGateRepository: MilestoneQualityGateRepository,
    private val appQualityGateRepository: AppQualityGateRepository,
    private val testProjectRepository: TestProjectRepository
) : ConfigService {

    override suspend fun saveTrack(
        groupId: String,
        trackId: String,
        apps: List<String>,
        testProjects: List<String>
    ) = transaction {
        val testProjectIds = validateTestProjects(groupId, testProjects)
        releaseTrackRepository.upsert(groupId, trackId)
        releaseTrackRepository.deleteApps(groupId, trackId)
        if (apps.isNotEmpty()) {
            releaseTrackRepository.insertApps(groupId, trackId, apps.toSet())
        }
        releaseTrackRepository.deleteTestProjects(groupId, trackId)
        if (testProjectIds.isNotEmpty()) {
            releaseTrackRepository.insertTestProjects(groupId, trackId, testProjectIds.toSet())
        }
    }

    override suspend fun getTracks(groupId: String): List<ReleaseTrackView> = transaction {
        val tracks = releaseTrackRepository.getList(groupId)
        tracks.map { track ->
            val milestones = milestoneRepository.getList(groupId, track.trackId)
            val latest = milestones.firstOrNull()
            val baseline = if (milestones.size > 1) milestones[1] else null
            val apps = releaseTrackRepository.getApps(groupId, track.trackId)
            ReleaseTrackView(
                trackId = track.trackId,
                createdAt = track.createdAt.toKotlinLocalDateTime(),
                milestoneCount = milestones.size,
                latest = latest?.let {
                    MilestoneLatestView(
                        milestoneId = it.milestoneId,
                        createdAt = it.createdAt.toKotlinLocalDateTime(),
                        baselineMilestoneId = baseline?.milestoneId
                    )
                },
                apps = apps,
                testProjects = releaseTrackRepository.getTestProjects(groupId, track.trackId)
            )
        }
    }

    override suspend fun getMilestones(groupId: String, trackId: String): List<MilestoneListItem> = transaction {
        milestoneRepository.getList(groupId, trackId).map { row ->
            MilestoneListItem(
                milestoneId = row.milestoneId,
                createdAt = row.createdAt.toKotlinLocalDateTime()
            )
        }
    }

    override suspend fun saveMilestone(groupId: String, trackId: String, payload: MilestonePayload) = transaction {
        require(payload.apps.isNotEmpty()) { "At least one app is required" }
        validateApps(groupId, trackId, payload)
        validateTestProjects(groupId, payload.testProjects)
        milestoneRepository.upsertMilestone(groupId, trackId, payload.milestoneId)
        milestoneRepository.deleteApps(groupId, trackId, payload.milestoneId)
        milestoneRepository.insertApps(groupId, trackId, payload.milestoneId, payload.apps)
        milestoneRepository.deleteTestProjects(groupId, trackId, payload.milestoneId)
        if (payload.testProjects.isNotEmpty()) {
            milestoneRepository.insertTestProjects(groupId, trackId, payload.milestoneId, payload.testProjects.distinct())
        }
    }

    private fun validateApps(
        groupId: String,
        trackId: String,
        payload: MilestonePayload
    ) {
        val validAppIds = milestoneRepository.getTrackAppIds(groupId, trackId)
        val invalidAppIds = payload.apps.map { it.appId }.filter { it !in validAppIds }
        require(invalidAppIds.isEmpty()) {
            "Apps not registered on track '$trackId': ${invalidAppIds.joinToString()}"
        }
    }

    private fun validateTestProjects(
        groupId: String,
        testProjects: List<String>
    ): List<String> {
        val testProjectIds = testProjects.distinct()
        val validTestProjectIds = testProjectRepository.getTestProjectIdsByGroupId(groupId)
        val invalidTestProjectIds = testProjectIds.filter { it !in validTestProjectIds }
        require(invalidTestProjectIds.isEmpty()) {
            "Test projects not registered in group '$groupId': ${invalidTestProjectIds.joinToString()}"
        }
        return testProjectIds
    }

    override suspend fun saveMilestoneOverallTargets(
        groupId: String,
        trackId: String,
        milestoneId: String,
        targets: OverallQualityGateTargets
    ) = transaction {
        milestoneQualityGateRepository.upsertOverall(groupId, trackId, milestoneId, targets)
    }

    override suspend fun saveMilestoneImpactTargets(
        groupId: String,
        trackId: String,
        milestoneId: String,
        targets: ImpactQualityGateTargets
    ) = transaction {
        milestoneQualityGateRepository.upsertImpact(groupId, trackId, milestoneId, targets)
    }

    override suspend fun getAppOverallTargets(groupId: String, appId: String): OverallQualityGateTargets? = transaction {
        appQualityGateRepository.getOverall(groupId, appId)
    }

    override suspend fun saveAppOverallTargets(groupId: String, appId: String, targets: OverallQualityGateTargets) = transaction {
        appQualityGateRepository.upsertOverall(groupId, appId, targets)
    }

    override suspend fun getAppImpactTargets(groupId: String, appId: String): ImpactQualityGateTargets? = transaction {
        appQualityGateRepository.getImpact(groupId, appId)
    }

    override suspend fun saveAppImpactTargets(groupId: String, appId: String, targets: ImpactQualityGateTargets) = transaction {
        appQualityGateRepository.upsertImpact(groupId, appId, targets)
    }

    override suspend fun getTestProjects(groupId: String): List<TestProjectView> = transaction {
        testProjectRepository.getTestProjectsByGroupId(groupId)
    }

    override suspend fun saveTestProject(groupId: String, payload: TestProjectPayload) = transaction {
        testProjectRepository.upsert(groupId, payload.testProjectId, payload.testType)
    }
}
