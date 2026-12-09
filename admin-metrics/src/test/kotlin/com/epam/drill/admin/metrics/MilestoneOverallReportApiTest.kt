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
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val testTrack = "track-1"
private const val testMilestone = "milestone-1"
private const val overallReportUrl =
    "/groups/$testGroup/release-tracks/$testTrack/milestones/$testMilestone/overall-report"

class MilestoneOverallReportApiTest : MetricsApiTests() {

    @Test
    fun `returns CALCULATING when milestone has no apps configured`() {
        havingData {
            // No config data
        }.expectThat {
            client.get(overallReportUrl).returnsSingle { data ->
                assertEquals("calculating", data["status"])
                assertNull(data["codeCoveragePercentage"])
                assertNull(data["methodsCoverage"])
                assertNull(data["passedTests"])
            }
        }
    }

    @Test
    fun `returns NOT_SET when build has coverage but no quality gate is configured`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method1 on build1
        }.apply {
            initMilestoneConfig(build1.appId, build1.buildId)
        }.expectThat {
            client.get(overallReportUrl).returnsSingle { data ->
                assertEquals("not_set", data["status"])
                assertNotNull(data["codeCoveragePercentage"])
                assertNotNull(data["methodsCoverage"])
            }
        }
    }

    @Test
    fun `returns FAILING when probe coverage is below configured target`() {
        // method1 (2 probes) covered, method2 (3 probes) not → 40% probe coverage; target 70%
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method1 on build1
        }.apply {
            initMilestoneConfig(build1.appId, build1.buildId, coverageTarget = 70)
        }.expectThat {
            client.get(overallReportUrl).returnsSingle { data ->
                assertEquals("failing", data["status"])
                val cov = data["codeCoveragePercentage"] as Map<*, *>
                assertEquals(false, cov["isPassed"])
                assertEquals(70.0, cov["targetPercentage"])
            }
        }
    }

    @Test
    fun `returns PASSING when all configured targets are met`() {
        // method1 fully covered → 100%; target 50%
        havingData {
            build1 has listOf(method1)
            test1 covers method1 with probesOf(1, 1) on build1
        }.apply {
            initMilestoneConfig(build1.appId, build1.buildId, coverageTarget = 50, methodsTarget = 50)
        }.expectThat {
            client.get(overallReportUrl).returnsSingle { data ->
                assertEquals("passing", data["status"])
                val cov = data["codeCoveragePercentage"] as Map<*, *>
                assertEquals(true, cov["isPassed"])
                val methods = data["methodsCoverage"] as Map<*, *>
                assertEquals(true, methods["isPassed"])
            }
        }
    }

    @Test
    fun `returns passedTests counts based on latest result per unique test definition`() {
        // test1 failed on method1 first and passed after (PASSED), test2 failed on method1 (FAILED) → 2 unique definitions: 1 passed, 1 failed
        havingData {
            build1 has listOf(method1)
            test1 of session1 failsOn method1 on build1
            test2 of session1 failsOn method1 on build1
            test1 of session2 covers method1 on build1
        }.apply {
            initMilestoneConfig(build1.appId, build1.buildId)
        }.expectThat {
            client.get(overallReportUrl).returnsSingle { data ->
                val passedTests = data["passedTests"] as? Map<*, *>
                assertNotNull(passedTests)
                assertEquals(2, (passedTests["totalCount"] as Number).toInt())
                assertEquals(1, (passedTests["passedCount"] as Number).toInt())
                assertEquals(1, (passedTests["failedCount"] as Number).toInt())
            }
        }
    }
}

private fun HttpClient.initMilestoneConfig(
    appId: String,
    buildId: String,
    coverageTarget: Int? = null,
    methodsTarget: Int? = null,
    testsTarget: Int? = null,
) = runBlocking {
    putReleaseTrack(testGroup, testTrack, listOf(appId))
    putMilestone(testGroup, testTrack, testMilestone, listOf(MilestoneAppInput(appId, buildId)))
    if (coverageTarget != null || methodsTarget != null || testsTarget != null) {
        putMilestoneOverallQualityGate(
            testGroup, testTrack, testMilestone,
            OverallQualityGateTargets(
                codeCoverageTargetPercentage = coverageTarget?.toDouble(),
                methodsCoverageTargetPercentage = methodsTarget?.toDouble(),
                passedTestsTargetPercentage = testsTarget?.toDouble(),
            )
        )
    }
}
