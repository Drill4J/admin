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
import com.epam.drill.admin.config.table.ReleaseTrackAppTable
import com.epam.drill.admin.config.table.ReleaseTrackTable
import com.epam.drill.admin.config.table.ReleaseTrackTestProjectTable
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
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val GROUP = "test-group"
private const val TRACK = "main"

class ReleaseTrackApiTest : DatabaseTests({ ConfigDatabaseConfig.init(it) }) {

    private lateinit var client: HttpClient

    @BeforeTest
    fun setUp() {
        client = drillApplication(configDIModule) {
            configRoutes()
        }.client
        insertTestProject("e2e")
        insertTestProject("smoke")
    }

    @AfterTest
    fun tearDown(): Unit = transaction {
        ReleaseTrackAppTable.deleteAll()
        ReleaseTrackTestProjectTable.deleteAll()
        ReleaseTrackTable.deleteAll()
        TestProjectTable.deleteAll()
    }

    @Test
    fun `given new track, put creates it in database and returns OK`(): Unit = runBlocking {
        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK", "apps": ["checkout", "inventory"], "testProjects": ["e2e", "smoke"]}""")
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }

        val body = client.get("groups/$GROUP/release-tracks/list").bodyAsText()
        assertTrue(body.contains("\"checkout\""))
        assertTrue(body.contains("\"inventory\""))
        assertTrue(body.contains("\"e2e\""))
        assertTrue(body.contains("\"smoke\""))
    }

    @Test
    fun `given existing track, put with same trackId returns OK`(): Unit = runBlocking {
        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK"}""")
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }

        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK"}""")
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }

        transaction {
            assertEquals(1, ReleaseTrackTable.selectAll()
                .where { ReleaseTrackTable.groupId eq GROUP }.count())
        }
    }

    @Test
    fun `given existing track with apps, second put replaces them`(): Unit = runBlocking {
        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK", "apps": ["checkout", "inventory"]}""")
        }

        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK", "apps": ["billing"]}""")
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }

        assertEquals(setOf("billing"), storedApps())
    }

    @Test
    fun `given existing track with test projects, second put replaces them`(): Unit = runBlocking {
        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK", "testProjects": ["e2e"]}""")
        }

        client.put("groups/$GROUP/release-tracks") {
            contentType(ContentType.Application.Json)
            setBody("""{"trackId": "$TRACK", "testProjects": ["smoke"]}""")
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }

        assertEquals(setOf("smoke"), storedTestProjects())
    }

    private fun insertTestProject(testProjectId: String) = transaction {
        TestProjectTable.insert {
            it[groupId] = GROUP
            it[this.testProjectId] = testProjectId
        }
    }

    private fun storedApps(): Set<String> = transaction {ReleaseTrackAppTable.selectAll()
        .where { ReleaseTrackAppTable.trackId eq TRACK }
        .map { it[ReleaseTrackAppTable.appId] }
        .toSet()
    }
    private fun storedTestProjects(): Set<String> = transaction {
        ReleaseTrackTestProjectTable.selectAll()
            .where { ReleaseTrackTestProjectTable.trackId eq TRACK }
            .map { it[ReleaseTrackTestProjectTable.testProjectId] }
            .toSet()
    }

}