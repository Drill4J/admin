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
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import com.jayway.jsonpath.JsonPath
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val testTrack = "track-1"
private const val baselineMilestone = "milestone-1"
private const val currentMilestone = "milestone-2"
private const val secondApp = "app-2"
private val secondAppBuild = InstancePayload(
    groupId = testGroup,
    appId = secondApp,
    instanceId = "instance-1",
    buildVersion = "1.0.0",
)
private const val appsUrl = "/groups/$testGroup/release-tracks/$testTrack/milestones/$currentMilestone/apps"

class MilestoneAppsApiTest : MetricsApiTests() {

    @Test
    fun `first milestone app has no baseline, change coverage and impact`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method1 on build1
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(testGroup, testTrack, currentMilestone, listOf(MilestoneAppInput(testApp, build1.buildId)))
            }
        }.expectThat {
            client.get(appsUrl).returns { rows ->
                val row = rows.single()
                assertEquals(testApp, row["appId"])
                assertEquals(build1.buildId, row["buildId"])
                assertNull(row["baselineBuildId"])
                assertNull(row["changeCoverage"])
                assertNull(row["impact"])
                val overall = row["overall"] as Map<*, *>
                assertNotNull(overall["codeCoveragePercentage"])
                assertNull(overall["isPassed"])
            }
        }
    }

    @Test
    fun `app with baseline build has change coverage and impact`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
            test1 of session2 covers method2 on build2
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(testGroup, testTrack, baselineMilestone, listOf(MilestoneAppInput(testApp, build1.buildId)))
                putMilestone(testGroup, testTrack, currentMilestone, listOf(MilestoneAppInput(testApp, build2.buildId)))
            }
        }.expectThat {
            client.get(appsUrl).returns { rows ->
                val row = rows.single()
                assertEquals(build1.buildId, row["baselineBuildId"])
                assertNotNull(row["changeCoverage"])
                assertNotNull(row["impact"])
            }
        }
    }

    @Test
    fun `overall isPassed is false when coverage is below milestone target`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method1 on build1
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(testGroup, testTrack, currentMilestone, listOf(MilestoneAppInput(testApp, build1.buildId)))
                putAppOverallQualityGate(
                    testGroup, testApp,
                    OverallQualityGateTargets(
                        codeCoverageTargetPercentage = 100.0,
                        methodsCoverageTargetPercentage = null,
                        passedTestsTargetPercentage = null,
                    ),
                )
            }
        }.expectThat {
            client.get(appsUrl).returns { rows ->
                val overall = rows.single()["overall"] as Map<*, *>
                assertEquals(false, overall["isPassed"])
                val code = overall["codeCoveragePercentage"] as Map<*, *>
                assertEquals(false, code["isPassed"])
            }
        }
    }

    @Test
    fun `pages apps with total`() {
        havingData {
            build1 has listOf(method1, method2)
            secondAppBuild has listOf(method1)
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp, secondApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(
                        MilestoneAppInput(testApp, build1.buildId),
                        MilestoneAppInput(secondApp, secondAppBuild.buildId),
                    ),
                )
            }
        }.expectThat {
            client.get(appsUrl) {
                parameter("page", 1)
                parameter("pageSize", 1)
            }.apply {
                val json = JsonPath.parse(bodyAsText())
                assertEquals(1, json.read<List<Any>>("$.data").size)
                assertEquals(2, json.read<Int>("$.paging.total"))
            }
            client.get(appsUrl) {
                parameter("page", 2)
                parameter("pageSize", 1)
            }.apply {
                val json = JsonPath.parse(bodyAsText())
                assertEquals(1, json.read<List<Any>>("$.data").size)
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
                putMilestone(testGroup, testTrack, currentMilestone, listOf(MilestoneAppInput(testApp, build1.buildId)))
            }
        }.expectThat {
            client.get(appsUrl) { parameter("sortBy", "invalidSortBy") }.apply {
                assertEquals(HttpStatusCode.BadRequest, status)
                assertTrue(bodyAsText().contains("Invalid sortBy"))
            }
        }
    }
}
