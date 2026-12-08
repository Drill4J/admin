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

import com.epam.drill.admin.config.ConfigDatabaseConfig
import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.repository.MilestoneQualityGateRepository
import com.epam.drill.admin.config.table.MilestoneQualityGateTable
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert

class MilestoneQualityGateRepositoryImpl : MilestoneQualityGateRepository {

    override fun upsertOverall(
        groupId: String,
        trackId: String,
        milestoneId: String,
        targets: OverallQualityGateTargets
    ) {
        MilestoneQualityGateTable.upsert(
            MilestoneQualityGateTable.groupId,
            MilestoneQualityGateTable.trackId,
            MilestoneQualityGateTable.milestoneId,
            onUpdateExclude = listOf(
                MilestoneQualityGateTable.impactCoverageTarget,
                MilestoneQualityGateTable.impactMethodsCoverageTarget,
                MilestoneQualityGateTable.impactPassedTestsTarget
            )
        ) {
            it[this.groupId] = groupId
            it[this.trackId] = trackId
            it[this.milestoneId] = milestoneId
            it[overallCoverageTarget] = targets.codeCoverageTargetPercentage?.toBigDecimal()
            it[overallMethodsCoverageTarget] = targets.methodsCoverageTargetPercentage?.toBigDecimal()
            it[overallPassedTestsTarget] = targets.passedTestsTargetPercentage?.toBigDecimal()
        }
    }

    override fun upsertImpact(
        groupId: String,
        trackId: String,
        milestoneId: String,
        targets: ImpactQualityGateTargets
    ) {
        MilestoneQualityGateTable.upsert(
            MilestoneQualityGateTable.groupId,
            MilestoneQualityGateTable.trackId,
            MilestoneQualityGateTable.milestoneId,
            onUpdateExclude = listOf(
                MilestoneQualityGateTable.overallCoverageTarget,
                MilestoneQualityGateTable.overallMethodsCoverageTarget,
                MilestoneQualityGateTable.overallPassedTestsTarget
            )
        ) {
            it[this.groupId] = groupId
            it[this.trackId] = trackId
            it[this.milestoneId] = milestoneId
            it[impactCoverageTarget] = targets.changeCodeCoverageTargetPercentage?.toBigDecimal()
            it[impactMethodsCoverageTarget] = targets.changeMethodsCoverageTargetPercentage?.toBigDecimal()
            it[impactPassedTestsTarget] = targets.impactedPassedTestsTargetPercentage?.toBigDecimal()
        }
    }

    override suspend fun getOverallTargets(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): OverallQualityGateTargets? = ConfigDatabaseConfig.transaction {
        MilestoneQualityGateTable.selectAll()
            .where {
                (MilestoneQualityGateTable.groupId eq groupId) and
                (MilestoneQualityGateTable.trackId eq trackId) and
                (MilestoneQualityGateTable.milestoneId eq milestoneId)
            }
            .firstOrNull()
            ?.let { row ->
                OverallQualityGateTargets(
                    codeCoverageTargetPercentage = row[MilestoneQualityGateTable.overallCoverageTarget]?.toDouble(),
                    methodsCoverageTargetPercentage = row[MilestoneQualityGateTable.overallMethodsCoverageTarget]?.toDouble(),
                    passedTestsTargetPercentage = row[MilestoneQualityGateTable.overallPassedTestsTarget]?.toDouble(),
                )
            }
    }

    override suspend fun getImpactTargets(
        groupId: String,
        trackId: String,
        milestoneId: String,
    ): ImpactQualityGateTargets? = ConfigDatabaseConfig.transaction {
        MilestoneQualityGateTable.selectAll()
            .where {
                (MilestoneQualityGateTable.groupId eq groupId) and
                (MilestoneQualityGateTable.trackId eq trackId) and
                (MilestoneQualityGateTable.milestoneId eq milestoneId)
            }
            .firstOrNull()
            ?.let { row ->
                ImpactQualityGateTargets(
                    changeCodeCoverageTargetPercentage = row[MilestoneQualityGateTable.impactCoverageTarget]?.toDouble(),
                    changeMethodsCoverageTargetPercentage = row[MilestoneQualityGateTable.impactMethodsCoverageTarget]?.toDouble(),
                    impactedPassedTestsTargetPercentage = row[MilestoneQualityGateTable.impactPassedTestsTarget]?.toDouble(),
                )
            }
    }
}
