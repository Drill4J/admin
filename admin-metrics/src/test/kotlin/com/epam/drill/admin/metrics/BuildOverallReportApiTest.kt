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

import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun overallReportUrl(build: InstancePayload) =
    "/groups/$testGroup/apps/$testApp/builds/${build.buildId}/overall-report?"

class AppOverallReportApiTest : MetricsApiTests() {

    @Test
    fun `returns NOT_SET when build has coverage but no quality gate is configured`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method1 on build1
        }.expectThat {
            client.get(overallReportUrl(build1)).returnsSingle { data ->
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
            initOverallConfig(coverageTarget = 70)
        }.expectThat {
            client.get(overallReportUrl(build1)).returnsSingle { data ->
                assertEquals("failing", data["status"])
                val cov = data["codeCoveragePercentage"] as Map<*, *>
                assertEquals(false, cov["isPassed"])
                assertEquals(70.0, cov["targetPercentage"])
            }
        }
    }

    @Test
    fun `returns PASSING when all configured targets are met`() {
        // method1 fully covered → 100% probe and method coverage; targets 50%
        havingData {
            build1 has listOf(method1)
            test1 covers method1 with probesOf(1, 1) on build1
        }.apply {
            initOverallConfig(coverageTarget = 50, methodsTarget = 50)
        }.expectThat {
            client.get(overallReportUrl(build1)).returnsSingle { data ->
                assertEquals("passing", data["status"])
                val cov = data["codeCoveragePercentage"] as Map<*, *>
                assertEquals(true, cov["isPassed"])
                val methods = data["methodsCoverage"] as Map<*, *>
                assertEquals(true, methods["isPassed"])
            }
        }
    }

    @Test
    fun `returns data for the requested build regardless of other builds`() {
        // build2 exists but we explicitly request build1
        havingData {
            build1 has listOf(method1)
            test1 covers method1 on build1
            build2 has listOf(method1, method2)
        }.apply {
            initOverallConfig(coverageTarget = 50)
        }.expectThat {
            client.get(overallReportUrl(build1)).returnsSingle { data ->
                assertEquals("passing", data["status"])
                assertEquals(build1.buildId, data["buildId"])
            }
        }
    }

    @Test
    fun `returns passedTests counts based on latest result per unique test definition`() {
        // test1 fails first then passes (counts as PASSED), test2 fails (counts as FAILED) → 1 passed, 1 failed
        havingData {
            build1 has listOf(method1)
            test1 of session1 failsOn method1 on build1
            test2 of session1 failsOn method1 on build1
            test1 of session2 covers method1 on build1
        }.apply {
            initOverallConfig()
        }.expectThat {
            client.get(overallReportUrl(build1)).returnsSingle { data ->
                val tests = data["passedTests"] as? Map<*, *>
                assertNotNull(tests)
                assertEquals(2, (tests["totalCount"] as Number).toInt())
                assertEquals(1, (tests["passedCount"] as Number).toInt())
                assertEquals(1, (tests["failedCount"] as Number).toInt())
            }
        }
    }
}

private fun HttpClient.initOverallConfig(
    coverageTarget: Int? = null,
    methodsTarget: Int? = null,
    testsTarget: Int? = null,
) = runBlocking {
    if (coverageTarget != null || methodsTarget != null || testsTarget != null) {
        putAppOverallQualityGate(
            testGroup, testApp,
            OverallQualityGateTargets(
                codeCoverageTargetPercentage = coverageTarget?.toDouble(),
                methodsCoverageTargetPercentage = methodsTarget?.toDouble(),
                passedTestsTargetPercentage = testsTarget?.toDouble(),
            )
        )
    }
}
