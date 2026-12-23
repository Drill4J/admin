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


import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.repository.AppQualityGateRepository
import com.epam.drill.admin.config.table.AppQualityGatesTable
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert

class AppQualityGateRepositoryImpl : AppQualityGateRepository {

    override fun getOverall(groupId: String, appId: String): OverallQualityGateTargets? {
        return AppQualityGatesTable.selectAll()
            .where { (AppQualityGatesTable.groupId eq groupId) and (AppQualityGatesTable.appId eq appId) }
            .singleOrNull()
            ?.let { row ->
                OverallQualityGateTargets(
                    codeCoverageTargetPercentage = row[AppQualityGatesTable.codeCoverageTarget]?.toDouble(),
                    methodsCoverageTargetPercentage = row[AppQualityGatesTable.methodCoverageTarget]?.toDouble(),
                    passedTestsTargetPercentage = row[AppQualityGatesTable.testsPassedTarget]?.toDouble()
                )
            }
    }

    override fun upsertOverall(groupId: String, appId: String, targets: OverallQualityGateTargets) {
        AppQualityGatesTable.upsert(
            AppQualityGatesTable.groupId,
            AppQualityGatesTable.appId,
            onUpdateExclude = listOf(
                AppQualityGatesTable.changeCoverageTarget,
                AppQualityGatesTable.changeMethodsCoverageTarget,
                AppQualityGatesTable.impactedTestsPassedTarget
            )
        ) {
            it[this.groupId] = groupId
            it[this.appId] = appId
            it[codeCoverageTarget] = targets.codeCoverageTargetPercentage?.toBigDecimal()
            it[methodCoverageTarget] = targets.methodsCoverageTargetPercentage?.toBigDecimal()
            it[testsPassedTarget] = targets.passedTestsTargetPercentage?.toBigDecimal()
        }
    }

    override fun getImpact(groupId: String, appId: String): ImpactQualityGateTargets? {
        return AppQualityGatesTable.selectAll()
            .where { (AppQualityGatesTable.groupId eq groupId) and (AppQualityGatesTable.appId eq appId) }
            .singleOrNull()
            ?.let { row ->
                ImpactQualityGateTargets(
                    changeCodeCoverageTargetPercentage = row[AppQualityGatesTable.changeCoverageTarget]?.toDouble(),
                    changeMethodsCoverageTargetPercentage = row[AppQualityGatesTable.changeMethodsCoverageTarget]?.toDouble(),
                    impactedPassedTestsTargetPercentage = row[AppQualityGatesTable.impactedTestsPassedTarget]?.toDouble()
                )
            }
    }

    override fun upsertImpact(groupId: String, appId: String, targets: ImpactQualityGateTargets) {
        AppQualityGatesTable.upsert(
            AppQualityGatesTable.groupId,
            AppQualityGatesTable.appId,
            onUpdateExclude = listOf(
                AppQualityGatesTable.codeCoverageTarget,
                AppQualityGatesTable.methodCoverageTarget,
                AppQualityGatesTable.testsPassedTarget
            )
        ) {
            it[this.groupId] = groupId
            it[this.appId] = appId
            it[changeCoverageTarget] = targets.changeCodeCoverageTargetPercentage?.toBigDecimal()
            it[changeMethodsCoverageTarget] = targets.changeMethodsCoverageTargetPercentage?.toBigDecimal()
            it[impactedTestsPassedTarget] = targets.impactedPassedTestsTargetPercentage?.toBigDecimal()
        }
    }
}
