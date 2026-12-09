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
import io.ktor.client.request.get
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
private const val testProject = "project-api"
private val secondAppBuild = InstancePayload(
    groupId = testGroup,
    appId = secondApp,
    instanceId = "instance-1",
    buildVersion = "1.0.0",
)
private const val milestoneUrl = "/groups/$testGroup/release-tracks/$testTrack/milestones/$currentMilestone"

class MilestoneChartsApiTest : MetricsApiTests() {

    @Test
    fun `apps overall chart returns one coverage entry per milestone app`() {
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
            client.get("$milestoneUrl/apps/overall-chart").returns { rows ->
                assertEquals(2, rows.size)
                rows.forEach { row ->
                    val coverage = row["coverage"] as Map<*, *>
                    assertTrue((coverage["probesTotal"] as Number).toInt() > 0)
                }
            }
        }
    }

    @Test
    fun `apps impact chart is empty without baseline`() {
        havingData {
            build1 has listOf(method1, method2)
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(testGroup, testTrack, currentMilestone, listOf(MilestoneAppInput(testApp, build1.buildId)))
            }
        }.expectThat {
            client.get("$milestoneUrl/apps/impact-chart").returns { rows ->
                assertTrue(rows.isEmpty())
            }
        }
    }

    @Test
    fun `apps impact chart omits apps missing from baseline`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
            secondAppBuild has listOf(method1)
        }.apply {
            runBlocking {
                putReleaseTrack(testGroup, testTrack, listOf(testApp, secondApp))
                putMilestone(
                    testGroup, testTrack, baselineMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                )
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(
                        MilestoneAppInput(testApp, build2.buildId),
                        MilestoneAppInput(secondApp, secondAppBuild.buildId),
                    ),
                )
            }
        }.expectThat {
            client.get("$milestoneUrl/apps/impact-chart?baselineMilestoneId=$baselineMilestone").returns { rows ->
                val row = rows.single()
                assertEquals(testApp, row["appId"])
                assertNotNull(row["changeCoverage"])
            }
        }
    }

    @Test
    fun `test types overall chart groups coverage by test type`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(testProject) covers method1 on build1
        }.apply {
            runBlocking {
                putTestProject(testGroup, testProject, testType = "api")
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                    listOf(testProject),
                )
            }
        }.expectThat {
            client.get("$milestoneUrl/test-types/overall-chart").returnsSingle { chart ->
                val byType = chart["byTestType"] as List<*>
                val entry = byType.single() as Map<*, *>
                assertEquals("api", entry["testType"])
                assertEquals(chart["probesTotal"], entry["probesTotal"])
                assertTrue((chart["probesTotal"] as Number).toInt() > 0)
                assertTrue((entry["probesCovered"] as Number).toInt() <= (chart["probesCovered"] as Number).toInt())
            }
        }
    }

    @Test
    fun `test types impact chart is empty without baseline`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(testProject) covers method1 on build1
        }.apply {
            runBlocking {
                putTestProject(testGroup, testProject, testType = "api")
                putReleaseTrack(testGroup, testTrack, listOf(testApp))
                putMilestone(
                    testGroup, testTrack, currentMilestone,
                    listOf(MilestoneAppInput(testApp, build1.buildId)),
                    listOf(testProject),
                )
            }
        }.expectThat {
            client.get("$milestoneUrl/test-types/impact-chart").returnsSingle { chart ->
                assertEquals(0, chart["probesTotal"])
                assertEquals(0, chart["probesCovered"])
                assertNull(chart["valuePercentage"])
                assertTrue((chart["byTestType"] as List<*>).isEmpty())
            }
        }
    }
}
