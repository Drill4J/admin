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
package com.epam.drill.admin.metrics.job

import com.epam.drill.admin.etl.service.EtlService
import com.epam.drill.admin.metrics.repository.BuildMetricsRepository
import com.epam.drill.admin.metrics.repository.TestMetricsRepository
import kotlinx.coroutines.runBlocking
import org.quartz.DisallowConcurrentExecution
import org.quartz.Job
import org.quartz.JobExecutionContext
import java.time.ZoneOffset

@DisallowConcurrentExecution
class DeleteMetricsDataJob(
    private val buildMetricsRepository: BuildMetricsRepository,
    private val testMetricsRepository: TestMetricsRepository,
    private val etlService: EtlService,
) : Job {
    override fun execute(context: JobExecutionContext) {
        val dataType = context.mergedJobDataMap.getString("dataType")
        val groupId = context.mergedJobDataMap.getString("groupId")
        runBlocking {
            when (dataType) {
                "build" -> {
                    val appId = context.mergedJobDataMap.getString("appId")
                    val buildId = context.mergedJobDataMap.getString("buildId")
                    val period = buildMetricsRepository.getInstanceDateRange(groupId, appId, buildId)
                    buildMetricsRepository.deleteAllBuildDataByBuildId(groupId, appId, buildId)
                    period?.let { (startedAt, stoppedAt) ->
                        val from = startedAt.atZone(ZoneOffset.systemDefault()).toLocalDate()
                        val to = stoppedAt.atZone(ZoneOffset.systemDefault()).toLocalDate()
                        etlService.reloadMergedCoverage(groupId, appId, from, to)
                    }
                }
                "app" -> {
                    val appId = context.mergedJobDataMap.getString("appId")
                    buildMetricsRepository.deleteAllAppDataByAppId(groupId, appId)
                }
                "testSession" -> {
                    val testProjectId = context.mergedJobDataMap.getString("testProjectId")
                    val testSessionId = context.mergedJobDataMap.getString("testSessionId")
                    val period = testMetricsRepository.getTestSessionDateRange(groupId, testSessionId)
                    val builds = testMetricsRepository.getAllTestSessionBuilds(groupId, testSessionId).associate {
                        it["app_id"] as String to it["build_id"] as String
                    }
                    testMetricsRepository.deleteAllTestDataByTestSessionId(groupId, testProjectId, testSessionId)
                    period?.let { (startedAt, stoppedAt) ->
                        val from = startedAt.atZone(ZoneOffset.systemDefault()).toLocalDate()
                        val to = stoppedAt.atZone(ZoneOffset.systemDefault()).toLocalDate()
                        builds.keys.forEach { appId ->
                            etlService.reloadMergedCoverage(groupId, appId, from, to)
                        }
                        builds.forEach { (appId, buildId) ->
                            etlService.reloadBuildCoverage(groupId, appId, buildId, from, to)
                        }
                    }
                }
                "testProject" -> {
                    val testProjectId = context.mergedJobDataMap.getString("testProjectId")
                    testMetricsRepository.deleteAllTestDataByTestProjectId(groupId, testProjectId)
                }
                "group" -> {
                    buildMetricsRepository.deleteAllGroupDataByGroupId(groupId)
                }
                "methodIgnoreRules" -> {
                    val appId = context.mergedJobDataMap.getString("appId")
                    etlService.reloadBuildMethods(groupId, appId)
                }
                else -> throw IllegalArgumentException("Unknown dataType: $dataType")
            }
        }
    }
}