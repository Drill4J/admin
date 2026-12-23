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
package com.epam.drill.admin.metrics

import com.epam.drill.admin.writer.rawdata.route.payload.BuildPayload
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationsApiTest : MetricsApiTests() {
    private suspend fun TestDataDsl.initTestData() {
        client.putBuild(BuildPayload(groupId = testGroup, appId = "app-1", buildVersion = "1.0.0"))
        client.putBuild(BuildPayload(groupId = testGroup, appId = "app-1", buildVersion = "2.0.0"))
        client.putBuild(BuildPayload(groupId = testGroup, appId = "app-2", buildVersion = "0.1.0"))
        client.putBuild(BuildPayload(groupId = "group-2", appId = "app-3", buildVersion = "0.0.1"))
    }

    @Test
    fun `given groupId, get applications service should return applications for specified group`() {
        havingData {
            initTestData()
        }.expectThat {
            client.get("/groups/$testGroup/apps").returns { data ->
                assertEquals(2, data.size)
                assertEquals(setOf("app-1", "app-2"), data.map { it["appId"] }.toSet())
            }
        }
    }

    @Test
    fun `given groupId and appId, get application should return the matching application`() {
        havingData {
            initTestData()
        }.expectThat {
            client.get("/groups/$testGroup/apps/app-1").returnsSingle { data ->
                assertEquals(testGroup, data["groupId"])
                assertEquals("app-1", data["appId"])
            }
        }
    }

    @Test
    fun `get application should return not found for an unknown application`() {
        havingData {
            initTestData()
        }.expectThat {
            val response = client.get("/groups/$testGroup/apps/unknown-app")
            assertEquals(HttpStatusCode.NotFound, response.status)
        }
    }
}