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
package com.epam.drill.admin.config.repository.impl

import com.epam.drill.admin.common.config.executeQueryReturnMap
import com.epam.drill.admin.config.repository.ReleaseTrackRepository
import com.epam.drill.admin.config.repository.ReleaseTrackRow
import com.epam.drill.admin.config.table.ReleaseTrackAppTable
import com.epam.drill.admin.config.table.ReleaseTrackTable
import com.epam.drill.admin.config.table.ReleaseTrackTestProjectTable
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert

class ReleaseTrackRepositoryImpl : ReleaseTrackRepository {

    override fun upsert(groupId: String, trackId: String) {
        ReleaseTrackTable.upsert(
            ReleaseTrackTable.groupId,
            ReleaseTrackTable.trackId,
            onUpdateExclude = listOf(ReleaseTrackTable.createdAt)
        ) {
            it[this.groupId] = groupId
            it[this.trackId] = trackId
        }
    }

    override fun deleteApps(groupId: String, trackId: String) {
        ReleaseTrackAppTable.deleteWhere {
            (ReleaseTrackAppTable.groupId eq groupId) and (ReleaseTrackAppTable.trackId eq trackId)
        }
    }

    override fun insertApps(groupId: String, trackId: String, appIds: Set<String>) {
        ReleaseTrackAppTable.batchInsert(appIds) { appId ->
            this[ReleaseTrackAppTable.groupId] = groupId
            this[ReleaseTrackAppTable.trackId] = trackId
            this[ReleaseTrackAppTable.appId] = appId
        }
    }

    override fun getList(groupId: String): List<ReleaseTrackRow> {
        return ReleaseTrackTable.selectAll()
            .where { ReleaseTrackTable.groupId eq groupId }
            .orderBy(ReleaseTrackTable.createdAt, SortOrder.ASC)
            .map { row ->
                ReleaseTrackRow(
                    trackId = row[ReleaseTrackTable.trackId],
                    createdAt = row[ReleaseTrackTable.createdAt]
                )
            }
    }

    override fun getListLight(groupId: String): List<ReleaseTrackRow> = getList(groupId)

    override fun getApps(groupId: String, trackId: String): List<String> {
        return ReleaseTrackAppTable.selectAll()
            .where { (ReleaseTrackAppTable.groupId eq groupId) and (ReleaseTrackAppTable.trackId eq trackId) }
            .map { it[ReleaseTrackAppTable.appId] }
    }

    override fun insertTestProjects(groupId: String, trackId: String, testProjectIds: Set<String>) {
        ReleaseTrackTestProjectTable.batchInsert(testProjectIds) { testProjectId ->
            this[ReleaseTrackTestProjectTable.groupId] = groupId
            this[ReleaseTrackTestProjectTable.trackId] = trackId
            this[ReleaseTrackTestProjectTable.testProjectId] = testProjectId
        }
    }

    override fun deleteTestProjects(groupId: String, trackId: String) {
        ReleaseTrackTestProjectTable.deleteWhere {
            (ReleaseTrackTestProjectTable.groupId eq groupId) and (ReleaseTrackTestProjectTable.trackId eq trackId)
        }
    }

    override fun getTestProjects(groupId: String, trackId: String): List<String> {
        return ReleaseTrackTestProjectTable.selectAll()
            .where {
                (ReleaseTrackTestProjectTable.groupId eq groupId) and (ReleaseTrackTestProjectTable.trackId eq trackId)
            }
            .map { it[ReleaseTrackTestProjectTable.testProjectId] }
    }
}
