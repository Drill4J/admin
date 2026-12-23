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

import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import kotlin.reflect.cast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val apiTests = "project-api"
private const val e2eTests = "project-e2e"

private fun chartUrl(build: InstancePayload, chart: String) =
    "/groups/$testGroup/apps/$testApp/builds/${build.buildId}/test-types/$chart"

class BuildChartsApiTest : MetricsApiTests() {

    @Test
    fun `overall test types chart groups build coverage by registered test type`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(apiTests) covers method1 on build1
            test2 of session2.testProjectId(e2eTests) covers method2 on build1
        }.apply {
            runBlocking {
                putTestProject(testGroup, apiTests, testType = "api")
                putTestProject(testGroup, e2eTests, testType = "e2e")
            }
        }.expectThat {
            client.get(chartUrl(build1, "overall-chart")).returnsSingle { chart ->
                val byType = (chart["byTestType"] as List<*>).map { it as Map<*, *> }
                assertTrue(byType.any { entry ->
                    entry["testType"] == "api" && entry["probesCovered"] == method1.probesCount
                }, "Expected to find test1 grouped under 'api' test type with correct coverage")
                assertTrue(byType.any { entry ->
                    entry["testType"] == "e2e" && entry["probesCovered"] == method2.probesCount
                }, "Expected to find test2 grouped under 'e2e' test type with correct coverage")
            }
        }
    }

    @Test
    fun `overall test types chart puts unregistered test projects into other`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(apiTests) covers method1 on build1
        }.expectThat {
            client.get(chartUrl(build1, "overall-chart")).returnsSingle { chart ->
                val byType = chart["byTestType"] as List<*>
                val entry = byType.single() as Map<*, *>
                assertEquals("other", entry["testType"])
            }
        }
    }

    @Test
    fun `impact test types chart is empty without baseline`() {
        havingData {
            build1 has listOf(method1, method2)
            test1 of session1.testProjectId(apiTests) covers method1 on build1
        }.apply {
            runBlocking {
                putTestProject(testGroup, apiTests, testType = "api")
            }
        }.expectThat {
            client.get(chartUrl(build1, "impact-chart")).returnsSingle { chart ->
                assertEquals(0, chart["probesTotal"])
                assertEquals(0, chart["probesCovered"])
                assertNull(chart["valuePercentage"])
                assertTrue((chart["byTestType"] as List<*>).isEmpty())
            }
        }
    }

    @Test
    fun `impact test types chart counts changed probes against baseline`() {
        havingData {
            build1 has listOf(method1, method2)
            build2 hasModified method2 comparedTo build1
            test1 of session1.testProjectId(apiTests) covers method2 on build2
        }.apply {
            runBlocking {
                putTestProject(testGroup, apiTests, testType = "api")
            }
        }.expectThat {
            client.get(chartUrl(build2, "impact-chart?baselineBuildId=${build1.buildId}")).returnsSingle { chart ->
                assertTrue((chart["probesTotal"] as Number).toInt() > 0)
                val byType = chart["byTestType"] as List<*>
                val entry = byType.single() as Map<*, *>
                assertEquals("api", entry["testType"])
                assertEquals(chart["probesTotal"], entry["probesTotal"])
                assertEquals(chart["probesCovered"], entry["probesCovered"])
            }
        }
    }
}
