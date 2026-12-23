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

import com.epam.drill.admin.config.model.TestProjectView
import com.epam.drill.admin.config.repository.TestProjectRepository
import com.epam.drill.admin.config.table.TestProjectTable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert

class TestProjectRepositoryImpl : TestProjectRepository {

    override fun getTestProjectIdsByGroupId(groupId: String): Set<String> {
        return TestProjectTable.selectAll()
            .where { TestProjectTable.groupId eq groupId }
            .map { it[TestProjectTable.testProjectId] }
            .toSet()
    }

    override fun getTestProjectsByGroupId(groupId: String): List<TestProjectView> {
        return TestProjectTable.selectAll()
            .where { TestProjectTable.groupId eq groupId }
            .orderBy(TestProjectTable.testProjectId)
            .map {
                TestProjectView(
                    testProjectId = it[TestProjectTable.testProjectId],
                    testType = it[TestProjectTable.testType]
                )
            }
    }

    override fun upsert(groupId: String, testProjectId: String, testType: String) {
        TestProjectTable.upsert(TestProjectTable.groupId, TestProjectTable.testProjectId) {
            it[this.groupId] = groupId
            it[this.testProjectId] = testProjectId
            it[this.testType] = testType
        }
    }
}
