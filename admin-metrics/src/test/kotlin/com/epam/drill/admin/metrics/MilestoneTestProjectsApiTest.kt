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

import com.epam.drill.admin.config.model.MilestoneAppInput
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import com.jayway.jsonpath.JsonPath
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val testTrack = "track-1"
private const val baselineMilestone = "milestone-1"
private const val currentMilestone = "milestone-2"
private const val secondApp = "app-2"
private const val projectA = "project-a"
private const val projectB = "project-b"
private val secondAppBuild = InstancePayload(
    groupId = testGroup,
    appId = secondApp,
    instanceId = "instance-1",
    buildVersion = "1.0.0",
)
private const val testProjectsUrl = "/groups/$testGroup/release-tracks/$testTrack/milestones/$currentMilestone/test-projects"

class MilestoneTestProjectsApiTest : MetricsApiTests() {

    @Test
    fun `first milestone test project has no impact and counts its tests`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(projectA) covers method1 on build1
        }.apply {
            runBlocking {
                putTestProject(testGroup, projectA, testType = "api")
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                    listOf(projectA),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl).returns { rows ->
                val row = rows.single()
                assertEquals(projectA, row["testProjectId"])
                assertEquals("api", row["testType"])
                assertEquals(1, row["affectedAppCount"])
                val overall = row["overall"] as Map<*, *>
                assertEquals(1, overall["totalTests"])
                assertNull(row["impact"])
            }
        }
    }

    @Test
    fun `milestone test project with baseline has impact statistics`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
            test1 of session2.testProjectId(projectA) covers method2 on build2
        }.apply {
            runBlocking {
                putTestProject(testGroup, projectA)
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, baselineMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                )
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build2.buildId)),
                    listOf(projectA),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl).returns { rows ->
                val impact = rows.single()["impact"] as Map<*, *>
                assertEquals(1, impact["totalTests"])
                assertEquals(0, impact["missedTests"])
            }
        }
    }

    @Test
    fun `test project without sessions is listed with zero counts`() {
        havingData {
            build1 has listOf(method1)
        }.apply {
            runBlocking {
                putTestProject(testGroup, projectB)
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                    listOf(projectB),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl).returns { rows ->
                val row = rows.single()
                assertEquals(projectB, row["testProjectId"])
                assertEquals(0, row["affectedAppCount"])
                val overall = row["overall"] as Map<*, *>
                assertEquals(0, overall["totalTests"])
                assertNull(row["impact"])
            }
        }
    }

    @Test
    fun `test project affected apps count distinct milestone apps`() {
        havingData {
            build1 has listOf(method1)
            secondAppBuild has listOf(method1)
            test1 of session1.testProjectId(projectA) covers method1 on build1
            test1 of session2.testProjectId(projectA) covers method1 on secondAppBuild
        }.apply {
            runBlocking {
                putTestProject(testGroup, projectA)
                putReleaseTrack(testGroup, testTrack, listOf(testApp, secondApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(
                        MilestoneAppInput(testApp, build1.buildId),
                        MilestoneAppInput(secondApp, secondAppBuild.buildId),
                    ),
                    listOf(projectA),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl).returns { rows ->
                assertEquals(2, rows.single()["affectedAppCount"])
            }
        }
    }

    @Test
    fun `pages test projects with total from milestone test projects`() {
        havingData {
            build1 has listOf(method1)
        }.apply {
            runBlocking {
                putTestProject(testGroup, projectA)
                putTestProject(testGroup, projectB)
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                    listOf(projectA, projectB),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl) {
                parameter("page", 1)
                parameter("pageSize", 1)
            }.apply {
                val json = JsonPath.parse(bodyAsText())
                assertEquals(1, json.read<List<Any>>("$.data").size)
                assertEquals(2, json.read<Int>("$.paging.total"))
            }
        }
    }

    @Test
    fun `given invalid sortBy, should return BadRequest`() {
        havingData {
            build1 has listOf(method1)
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                )
            }
        }.expectThat {
            client.get(testProjectsUrl) { parameter("sortBy", "invalidSortBy") }.apply {
                assertEquals(HttpStatusCode.BadRequest, status)
                assertTrue(bodyAsText().contains("Invalid sortBy"))
            }
        }
    }
}
