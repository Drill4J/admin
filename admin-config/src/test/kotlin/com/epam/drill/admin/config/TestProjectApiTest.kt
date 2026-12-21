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
package com.epam.drill.admin.config

import com.epam.drill.admin.config.route.configRoutes
import com.epam.drill.admin.config.table.TestProjectTable
import com.epam.drill.admin.test.DatabaseTests
import com.epam.drill.admin.test.drillApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.deleteAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val GROUP = "test-group"

class TestProjectApiTest : DatabaseTests({ ConfigDatabaseConfig.init(it) }) {

    private lateinit var client: HttpClient

    @BeforeTest
    fun setUp() {
        client = drillApplication(configDIModule) {
            configRoutes()
        }.client
    }

    @AfterTest
    fun tearDown(): Unit = transaction {
        TestProjectTable.deleteAll()
    }

    @Test
    fun `given registered test projects, get returns them with type sorted by id`(): Unit = runBlocking {
        save(GROUP, "smoke", "auto")
        save(GROUP, "e2e", "manual")

        client.get("groups/$GROUP/test-projects").apply {
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(
                """{"data":[{"testProjectId":"e2e","testType":"manual"},{"testProjectId":"smoke","testType":"auto"}]}""",
                bodyAsText().replace(" ", "")
            )
        }
    }

    @Test
    fun `given test projects in another group, get does not return them`(): Unit = runBlocking {
        save("other-group", "e2e", "auto")

        client.get("groups/$GROUP/test-projects").apply {
            assertEquals("""{"data":[]}""", bodyAsText().replace(" ", ""))
        }
    }

    private suspend fun save(groupId: String, testProjectId: String, testType: String) {
        client.put("groups/$groupId/test-projects") {
            contentType(ContentType.Application.Json)
            setBody("""{"testProjectId": "$testProjectId", "testType": "$testType"}""")
        }.apply { assertEquals(HttpStatusCode.OK, status) }
    }
}