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

import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private fun impactReportUrl(build: InstancePayload, baseline: InstancePayload) =
    "/groups/$testGroup/apps/$testApp/builds/${build.buildId}/impact-report?&baselineBuildId=${baseline.buildId}"

class AppImpactReportApiTest : MetricsApiTests() {

    @Test
    fun `returns NOT_SET when build has change coverage but no quality gate is configured`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
            test1 covers method2 on build2
        }.expectThat {
            client.get(impactReportUrl(build2, build1)).returnsSingle { data ->
                assertEquals("not_set", data["status"])
                assertEquals(build1.buildId, data["baselineBuildId"])
                assertNotNull(data["codeCoveragePercentage"])
                assertNotNull(data["methodsCoverage"])
            }
        }
    }

    @Test
    fun `returns FAILING when change coverage is below configured target`() {
        // method2 is modified in build2 and not covered → 0% change coverage; target 70%
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
        }.apply {
            initImpactConfig(coverageTarget = 70)
        }.expectThat {
            client.get(impactReportUrl(build2, build1)).returnsSingle { data ->
                assertEquals("failing", data["status"])
                val cov = data["codeCoveragePercentage"] as Map<*, *>
                assertEquals(false, cov["isPassed"])
                assertEquals(70.0, cov["targetPercentage"])
                val methods = data["methodsCoverage"] as Map<*, *>
                assertEquals(1, (methods["totalCount"] as Number).toInt())
                assertEquals(1, (methods["missedCount"] as Number).toInt())
            }
        }
    }

    @Test
    fun `returns PASSING when all configured targets are met`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method2 on build1
            build2 hasModified method2 comparedTo build1
            test1 of session2 covers method2 on build2
        }.apply {
            initImpactConfig(coverageTarget = 50, methodsTarget = 50, testsTarget = 50)
        }.expectThat {
            client.get(impactReportUrl(build2, build1)).returnsSingle { data ->
                assertEquals("passing", data["status"])
                val tests = data["passedTests"] as Map<*, *>
                assertEquals(1, (tests["totalCount"] as Number).toInt())
                assertEquals(1, (tests["passedCount"] as Number).toInt())
                assertEquals(0, (tests["missedCount"] as Number).toInt())
            }
        }
    }

    @Test
    fun `counts impacted tests that were never executed as missed`() {
        // test1 and test2 both map to method2; only test1 runs on build2
        havingData {
            build1 has listOf(method1, method2)
            test1 covers method2 on build1
            test2 covers method2 on build1
            build2 hasModified method2 comparedTo build1
            test1 of session2 covers method2 on build2
        }.apply {
            initImpactConfig(testsTarget = 80)
        }.expectThat {
            client.get(impactReportUrl(build2, build1)).returnsSingle { data ->
                assertEquals("failing", data["status"])
                val tests = data["passedTests"] as Map<*, *>
                assertEquals(2, (tests["totalCount"] as Number).toInt())
                assertEquals(1, (tests["passedCount"] as Number).toInt())
                assertEquals(0, (tests["failedCount"] as Number).toInt())
                assertEquals(1, (tests["missedCount"] as Number).toInt())
                assertEquals(false, tests["isPassed"])
            }
        }
    }

    @Test
    fun `tests check passes when there are no impacted tests`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
        }.apply {
            initImpactConfig(testsTarget = 80)
        }.expectThat {
            client.get(impactReportUrl(build2, build1)).returnsSingle { data ->
                assertEquals("passing", data["status"])
                val tests = data["passedTests"] as Map<*, *>
                assertEquals(0, (tests["totalCount"] as Number).toInt())
                assertEquals(true, tests["isPassed"])
            }
        }
    }
}

private fun HttpClient.initImpactConfig(
    coverageTarget: Int? = null,
    methodsTarget: Int? = null,
    testsTarget: Int? = null,
) = runBlocking {
    if (coverageTarget != null || methodsTarget != null || testsTarget != null) {
        putAppImpactQualityGate(
            testGroup, testApp,
            ImpactQualityGateTargets(
                changeCodeCoverageTargetPercentage = coverageTarget?.toDouble(),
                changeMethodsCoverageTargetPercentage = methodsTarget?.toDouble(),
                impactedPassedTestsTargetPercentage = testsTarget?.toDouble(),
            )
        )
    }
}
