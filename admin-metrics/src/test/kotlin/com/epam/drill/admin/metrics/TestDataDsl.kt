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

import com.epam.drill.admin.common.scheduler.DrillScheduler
import com.epam.drill.admin.common.scheduler.deleteMetricsDataJobKey
import com.epam.drill.admin.config.configDIModule
import com.epam.drill.admin.config.route.configRoutes
import com.epam.drill.admin.metrics.config.etlDIModule
import com.epam.drill.admin.metrics.config.metricsDIModule
import com.epam.drill.admin.etl.job.IncrementalRunEtlJob
import com.epam.drill.admin.etl.job.incrementalRunEtlJobKey
import com.epam.drill.admin.etl.route.etlManagementRoutes
import com.epam.drill.admin.metrics.job.DeleteMetricsDataJob
import com.epam.drill.admin.metrics.route.appsRoutes
import com.epam.drill.admin.metrics.route.groupRoutes
import com.epam.drill.admin.metrics.route.legacyMetricsRoutes
import com.epam.drill.admin.metrics.route.releaseTracksRoutes
import com.epam.drill.admin.metrics.route.testsRoutes
import com.epam.drill.admin.metrics.views.ChangeType
import com.epam.drill.admin.metrics.views.TestImpactStatus
import com.epam.drill.admin.test.StubDrillScheduler
import com.epam.drill.admin.test.drillApplication
import com.epam.drill.admin.test.drillClient
import com.epam.drill.admin.test.waitUntilInBlocking
import com.epam.drill.admin.writer.rawdata.config.dataManagementServicesDIModule
import com.epam.drill.admin.writer.rawdata.config.rawDataServicesDIModule
import com.epam.drill.admin.writer.rawdata.route.dataIngestRoutes
import com.epam.drill.admin.writer.rawdata.route.dataManagementReadRoutes
import com.epam.drill.admin.writer.rawdata.route.dataManagementWriteRoutes
import com.epam.drill.admin.writer.rawdata.route.payload.BuildPayload
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import com.epam.drill.admin.writer.rawdata.route.payload.TestSessionPayload
import com.epam.drill.admin.writer.rawdata.route.payload.SingleMethodPayload
import com.epam.drill.admin.writer.rawdata.route.payload.TestDetails
import com.epam.drill.admin.writer.rawdata.route.payload.TestResult
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.parameter
import io.ktor.server.routing.route
import kotlinx.coroutines.runBlocking
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.instance
import org.kodein.di.singleton

val scheduler = DI.Module("testModule") {
    bind<DrillScheduler>() with singleton {
        StubDrillScheduler(
            mapOf(
                incrementalRunEtlJobKey to instance<IncrementalRunEtlJob>(),
                deleteMetricsDataJobKey to instance<DeleteMetricsDataJob>()
            )
        )
    }
}

fun havingData(testsData: suspend TestDataDsl.() -> Unit): HttpClient {
    return runBlocking {
        drillApplication(
            rawDataServicesDIModule,
            dataManagementServicesDIModule,
            metricsDIModule,
            etlDIModule,
            configDIModule,
            scheduler, configuration = {
                put("drill.etl.lockLeaseSeconds", "5")
                put("drill.etl.lockRetryDelaySeconds", "1")
                put("drill.etl.lockAttempts", "1")
                put("drill.etl.maxWorkers", "1")
                put("drill.rawData.queue.capacity", "0")
            }) {
            dataIngestRoutes()
            dataManagementWriteRoutes()
            dataManagementReadRoutes()
            legacyMetricsRoutes()
            groupRoutes()
            appsRoutes()
            releaseTracksRoutes()
            testsRoutes()
            configRoutes()
            route("/metrics") {
                etlManagementRoutes()
            }
        }.drillClient().apply {
            val testDataDsl = TestDataDsl(this)
            testsData(testDataDsl)
            testDataDsl.build()
            reloadMetrics()
            reloadSessions(testDataDsl.sessions)
        }
    }
}

class TestSessionMap(
    val test: TestDetails,
    val session: TestSessionPayload,
)

class TestCoverageMap(
    val test: TestDetails,
    val session: TestSessionPayload,
    val result: TestResult,
    val method: SingleMethodPayload,
    val probes: IntArray
)

class MethodComparison(
    val build: InstancePayload,
    val method: SingleMethodPayload,
    val changeType: ChangeType
)

data class MethodCoverage(
    val method: SingleMethodPayload,
    val coverageRate: Double
)

val Int.percent: Double
    get() = this / 100.0

data class ImpactedMethods(
    val methods: List<SingleMethodPayload>,
    val build: InstancePayload,
    val impactedStatus: TestImpactStatus,
)

class TestDataDsl(val client: HttpClient) {
    private val builds = linkedMapOf<BuildPayload, MutableList<SingleMethodPayload>>()
    private val instances = linkedMapOf<InstancePayload, MutableList<SingleMethodPayload>>()
    val sessions = mutableSetOf<Pair<String, String>>()

    suspend fun build() {
        builds.forEach { (b, m) -> client.sendBuild(b, m) }
        instances.forEach { (b, m) -> client.deployInstance(b, m) }
    }

    suspend infix fun BuildPayload.has(methods: List<SingleMethodPayload>) {
        val newMethods = methods.recalcProbesStartPos()
        builds[this] = ArrayList(newMethods)
    }

    suspend infix fun InstancePayload.has(methods: List<SingleMethodPayload>) {
        val newMethods = methods.recalcProbesStartPos()
        instances[this] = ArrayList(newMethods)
    }

    suspend infix fun InstancePayload.hasModified(method: SingleMethodPayload) =
        MethodComparison(this, method, ChangeType.MODIFIED)

    suspend infix fun InstancePayload.hasNew(method: SingleMethodPayload) =
        MethodComparison(this, method, ChangeType.NEW)

    suspend infix fun InstancePayload.hasDeleted(method: SingleMethodPayload) =
        MethodComparison(this, method, ChangeType.DELETED)

    suspend infix fun TestDetails.of(session: TestSessionPayload): TestSessionMap {
        sessions.add(session.groupId to session.id)
        return TestSessionMap(this, session = session)
    }

    suspend infix fun TestSessionMap.covers(method: SingleMethodPayload): TestCoverageMap {
        return TestCoverageMap(this.test, this.session, TestResult.PASSED, method, IntArray(method.probesCount) { 1 })
    }

    suspend infix fun TestSessionMap.failsOn(method: SingleMethodPayload): TestCoverageMap {
        return TestCoverageMap(this.test, this.session, TestResult.FAILED, method, IntArray(method.probesCount) { 1 })
    }

    suspend infix fun TestDetails.covers(method: SingleMethodPayload): TestCoverageMap {
        sessions.add(session1.groupId to session1.id)
        return TestCoverageMap(this, session1, TestResult.PASSED, method, IntArray(method.probesCount) { 1 })
    }

    suspend infix fun TestDetails.failsOn(method: SingleMethodPayload): TestCoverageMap {
        sessions.add(session1.groupId to session1.id)
        return TestCoverageMap(this, session1, TestResult.FAILED, method, IntArray(method.probesCount) { 1 })
    }

    suspend infix fun TestCoverageMap.with(probes: IntArray): TestCoverageMap {
        return TestCoverageMap(this.test, this.session, this.result, this.method, probes)
    }

    suspend infix fun MethodComparison.comparedTo(baseline: InstancePayload) {
        val baselineMethods = instances.getOrDefault(baseline, ArrayList())
        val targetMethods = instances.getOrDefault(this.build, ArrayList(baselineMethods)).toMutableList()
        when (this.changeType) {
            ChangeType.NEW -> {
                targetMethods.add(this.method)
            }

            ChangeType.MODIFIED -> {
                targetMethods.removeIf { isSignatureEqual(it, this.method) }
                targetMethods.add(this.method.changed())
            }

            ChangeType.DELETED -> {
                targetMethods.removeIf { isSignatureEqual(it, this.method) }
            }

            ChangeType.EQUAL -> {
                // no changes
            }
        }
        val newTargetMethods = targetMethods.recalcProbesStartPos()
        instances.put(this.build, newTargetMethods)
    }

    private fun List<SingleMethodPayload>.recalcProbesStartPos(): MutableList<SingleMethodPayload> {
        val resultList = mutableListOf<SingleMethodPayload>()
        var nextMethodProbesStartPos = 0
        this.forEach {
            val newMethod = it.setProbesStartPos(nextMethodProbesStartPos)
            nextMethodProbesStartPos = newMethod.probesStartPos + newMethod.probesCount
            resultList += newMethod
        }
        resultList.sortBy { it.probesStartPos }
        return resultList
    }

    suspend infix fun InstancePayload.hasTheSameMethodsComparedTo(
        baseline: InstancePayload
    ) {
        val otherMethods = instances.getOrDefault(baseline, ArrayList())
        instances.put(this, ArrayList(otherMethods))
    }

    private fun isSignatureEqual(one: SingleMethodPayload, other: SingleMethodPayload) =
        one.classname == other.classname &&
                one.name == other.name &&
                one.params == other.params &&
                one.returnType == other.returnType

    suspend infix fun TestCoverageMap.on(build: InstancePayload) {
        val methods = instances[build]?.associate {
            if (isSignatureEqual(it, this.method))
                it to this.probes
            else
                it to IntArray(it.probesCount) { 0 }
        }?.map { it.key to it.value }?.toTypedArray() ?: arrayOf(
            this.method to this.probes
        )
        client.launchTest(
            this.session, this.test, build, methods, this.result
        )
    }
}

fun HttpClient.expectThat(
    onFailed: suspend HttpClient.() -> Unit = { reloadMetrics() },
    checks: suspend ExpectationDsl.(HttpClient) -> Unit
): HttpClient {
    val client = this
    waitUntilInBlocking(onAssertionFailed = { onFailed() }) {
        checks(ExpectationDsl(client), client)
    }
    return this
}

fun HttpClient.whenExecuting(body: suspend HttpClient.() -> Unit): HttpClient {
    val client = this
    runBlocking {
        client.body()
    }
    return this
}

class ExpectationDsl(
    val client: HttpClient,
    var parameters: HttpRequestBuilder.() -> Unit = {}
) {

    suspend infix fun SingleMethodPayload.isEqualOn(build: InstancePayload) =
        MethodComparison(build, this, ChangeType.EQUAL)

    suspend infix fun SingleMethodPayload.isNewOn(build: InstancePayload) =
        MethodComparison(build, this, ChangeType.NEW)

    suspend infix fun SingleMethodPayload.isModifiedOn(build: InstancePayload) =
        MethodComparison(build, this, ChangeType.MODIFIED)

    suspend infix fun SingleMethodPayload.isDeletedOn(build: InstancePayload) =
        MethodComparison(build, this, ChangeType.DELETED)

    suspend infix fun MethodComparison.comparedTo(baseline: InstancePayload) {
        val comparison = this
        client.getBuildChanges(
            build = comparison.build,
            baselineBuild = baseline,
            otherParameters = {
                when (comparison.changeType) {
                    ChangeType.DELETED -> parameter("changeTypes", "deleted")
                    ChangeType.NEW -> parameter("changeTypes", "new")
                    ChangeType.MODIFIED -> parameter("changeTypes", "modified")
                    ChangeType.EQUAL -> parameter("changeTypes", "equal")
                }
                parameters()
            }
        ).returns { data ->
            when (comparison.changeType) {
                ChangeType.MODIFIED -> comparison.method.assertMethodIsModified(data)
                ChangeType.NEW -> comparison.method.assertMethodIsNew(data)
                ChangeType.DELETED -> comparison.method.assertMethodIsDeleted(data)
                ChangeType.EQUAL -> comparison.method.assertMethodIsEqual(data)
            }
        }
    }

    suspend infix fun SingleMethodPayload.isCoveredOn(build: InstancePayload) {
        client.getCoverage(build, parameters).returns { data ->
            this.assertThatMethodIsCovered(data)
        }
    }

    suspend infix fun SingleMethodPayload.isNotCoveredOn(build: InstancePayload) {
        client.getCoverage(build, parameters).returns { data ->
            this.assertThatMethodIsNotCovered(data)
        }
    }

    suspend infix fun SingleMethodPayload.isCoveredBy(percent: Double) = MethodCoverage(this, percent)

    suspend infix fun MethodCoverage.on(build: InstancePayload) {
        client.getCoverage(build, parameters).returns { data ->
            this.method.assertThatMethodIsCoveredBy(data, this.coverageRate)
        }
    }


    suspend fun with(parameters: HttpRequestBuilder.() -> Unit) {
        this.parameters = parameters
    }

    suspend infix fun TestDetails.isImpactedOn(build: InstancePayload) =
        ImpactedTests(listOf(this), build, TestImpactStatus.IMPACTED)

    suspend infix fun List<TestDetails>.areImpactedOn(build: InstancePayload) =
        ImpactedTests(this, build, TestImpactStatus.IMPACTED)

    suspend infix fun TestDetails.isNotImpactedOn(build: InstancePayload) =
        ImpactedTests(listOf(this), build, TestImpactStatus.NOT_IMPACTED)

    suspend infix fun TestDetails.hasUnknownImpactOn(build: InstancePayload) =
        ImpactedTests(listOf(this), build, TestImpactStatus.UNKNOWN_IMPACT)

    suspend infix fun ImpactedTests.comparedTo(baseline: InstancePayload) {
        client.postImpactedTests(this.build, baseline, this.impactStatus).returns { data ->
            when (this.impactStatus) {
                TestImpactStatus.IMPACTED -> this.tests.forEach { it.assertTestIsImpacted(data) }
                TestImpactStatus.NOT_IMPACTED -> this.tests.forEach { it.assertTestIsNotImpacted(data) }
                TestImpactStatus.UNKNOWN_IMPACT -> this.tests.forEach { it.assertTestHasUnknownImpact(data) }
            }
        }
    }

    data class ImpactedTests(
        val tests: List<TestDetails>,
        val build: InstancePayload,
        val impactStatus: TestImpactStatus,
    )

    suspend infix fun SingleMethodPayload.isImpactedOn(build: InstancePayload) =
        ImpactedMethods(listOf(this), build, TestImpactStatus.IMPACTED)

    suspend infix fun SingleMethodPayload.isNotImpactedOn(build: InstancePayload) =
        ImpactedMethods(listOf(this), build, TestImpactStatus.NOT_IMPACTED)

    suspend infix fun SingleMethodPayload.hasUnknownImpactOn(build: InstancePayload) =
        ImpactedMethods(listOf(this), build, TestImpactStatus.UNKNOWN_IMPACT)

    suspend infix fun ImpactedMethods.comparedTo(baseline: InstancePayload) {
        client.getBuildChanges(this.build, baseline, hasImpactedTests = true, otherParameters = parameters)
            .returns { data ->
                when (this.impactedStatus) {
                    TestImpactStatus.IMPACTED -> this.methods.forEach { it.assertMethodIsImpacted(data) }
                    TestImpactStatus.NOT_IMPACTED -> this.methods.forEach { it.assertMethodIsNotImpacted(data) }
                    TestImpactStatus.UNKNOWN_IMPACT -> this.methods.forEach { it.assertMethodHasUnknownImpact(data) }
                }
            }
    }
}
