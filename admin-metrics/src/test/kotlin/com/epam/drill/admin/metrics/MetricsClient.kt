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

import com.epam.drill.admin.config.ConfigDatabaseConfig
import com.epam.drill.admin.config.model.AppImpactGateTargets
import com.epam.drill.admin.config.model.AppOverallGateTargets
import com.epam.drill.admin.config.model.ImpactQualityGateTargets
import com.epam.drill.admin.config.model.MilestoneAppInput
import com.epam.drill.admin.config.model.MilestonePayload
import com.epam.drill.admin.config.model.OverallQualityGateTargets
import com.epam.drill.admin.config.model.ReleaseTrackPayload
import com.epam.drill.admin.config.table.ReleaseTrackAppTable
import com.epam.drill.admin.metrics.views.TestImpactStatus
import com.epam.drill.admin.test.withTransaction
import com.epam.drill.admin.writer.rawdata.route.payload.InstancePayload
import com.epam.drill.admin.writer.rawdata.route.payload.SingleMethodPayload
import com.epam.drill.admin.writer.rawdata.route.payload.TestDetails
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.exposed.sql.insert
import kotlin.test.assertEquals
import kotlin.test.assertTrue

suspend fun HttpClient.postImpactedTests(
    build: InstancePayload,
    baselineBuild: InstancePayload,
    impactStatus: TestImpactStatus = TestImpactStatus.IMPACTED,
    otherParameters: MutableMap<String, Any?>.() -> Unit = {}
): HttpResponse {
    val extras = mutableMapOf<String, Any?>()
    extras.otherParameters()
    extras.putIfAbsent("impactStatuses", listOf(impactStatus.name))
    val body = buildJsonObject {
        extras.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is String -> put(key, value)
                is Number -> put(key, value)
                is Boolean -> put(key, value)
                is List<*> -> put(
                    key,
                    JsonArray(value.map { item -> JsonPrimitive(item.toString()) })
                )

                else -> put(key, value.toString())
            }
        }
    }
    return post("/groups/${build.groupId}/apps/${build.appId}/builds/${build.buildId}/impacted-tests") {
        parameter("baselineBuildId", baselineBuild.buildId)
        contentType(ContentType.Application.Json)
        setBody(body)
    }.assertSuccessStatus()
}

suspend fun HttpClient.postImpactedTestsFilterOptions(
    build: InstancePayload,
    baselineBuild: InstancePayload,
    otherParameters: MutableMap<String, Any?>.() -> Unit = {}
): HttpResponse {
    val extras = mutableMapOf<String, Any?>()
    extras.otherParameters()
    val body = buildJsonObject {
        extras.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is String -> put(key, value)
                is Number -> put(key, value)
                is Boolean -> put(key, value)
                is List<*> -> put(
                    key,
                    JsonArray(value.map { item -> JsonPrimitive(item.toString()) })
                )

                else -> put(key, value.toString())
            }
        }
    }
    return post("/groups/${build.groupId}/apps/${build.appId}/builds/${build.buildId}/impacted-tests/filter-options") {
        parameter("baselineBuildId", baselineBuild.buildId)
        contentType(ContentType.Application.Json)
        setBody(body)
    }.assertSuccessStatus()
}

suspend fun HttpClient.getBuildChanges(
    build: InstancePayload,
    baselineBuild: InstancePayload,
    hasImpactedTests: Boolean? = null,
    otherParameters: HttpRequestBuilder.() -> Unit = {}
): HttpResponse {
    return get("/groups/${build.groupId}/apps/${build.appId}/builds/${build.buildId}/changes") {
        parameter("baselineBuildId", baselineBuild.buildId)
        if (hasImpactedTests == true) {
            parameter("hasImpactedTests", true)
        }
        otherParameters()
    }.assertSuccessStatus()
}

suspend fun HttpClient.getImpactedMethods(
    build: InstancePayload,
    baselineBuild: InstancePayload,
    otherParameters: HttpRequestBuilder.() -> Unit = {}
): HttpResponse {
    return get("/groups/${build.groupId}/apps/${build.appId}/builds/${build.buildId}/impacted-methods") {
        parameter("baselineBuildId", baselineBuild.buildId)
        otherParameters()
    }.assertSuccessStatus()
}

suspend fun HttpClient.getCoverage(
    build: InstancePayload,
    otherParameters: HttpRequestBuilder.() -> Unit
): HttpResponse {
    return get("/groups/${build.groupId}/apps/${build.appId}/builds/${build.buildId}/methods") {
        otherParameters()
    }.assertSuccessStatus()
}

suspend fun HttpClient.postMethodIgnoreRule(
    groupId: String,
    appId: String,
    namePattern: String? = null,
    classnamePattern: String? = null,
): HttpResponse {
    return put("/groups/${groupId}/apps/${appId}/exclusion-rules") {
        contentType(ContentType.Application.Json)
        setBody(buildJsonArray {
            add(buildJsonObject {
                namePattern?.let { put("namePattern", it) }
                classnamePattern?.let { put("classnamePattern", it) }
            })
        }.toString())
    }.assertSuccessStatus()
}

suspend fun HttpClient.syncMethodIgnoreRules(
    groupId: String,
    appId: String,
    namePatterns: List<String> = emptyList(),
    classnamePatterns: List<String> = emptyList(),
    classnameAndNamePatterns: List<Pair<String, String>> = emptyList(),
): HttpResponse {
    val rules = buildJsonArray {
        namePatterns.forEach { pattern ->
            add(buildJsonObject {
                put("namePattern", pattern)
            })
        }
        classnamePatterns.forEach { pattern ->
            add(buildJsonObject {
                put("classnamePattern", pattern)
            })
        }
        classnameAndNamePatterns.forEach { (classnamePattern, namePattern) ->
            add(buildJsonObject {
                put("classnamePattern", classnamePattern)
                put("namePattern", namePattern)
            })
        }
    }
    return put("/groups/${groupId}/apps/${appId}/exclusion-rules") {
        contentType(ContentType.Application.Json)
        setBody(rules.toString())
    }.assertSuccessStatus()
}

suspend fun HttpClient.postReleaseTrack(
    groupId: String,
    trackId: String,
    apps: List<String>,
): HttpResponse {
    val response = post("/groups/$groupId/release-tracks") {
        contentType(ContentType.Application.Json)
        setBody(ReleaseTrackPayload(trackId))
    }.assertSuccessStatus()
    // TODO No API exists for registering apps on a release track
    withTransaction(ConfigDatabaseConfig.database) {
        apps.forEach { appId ->
            ReleaseTrackAppTable.insert {
                it[ReleaseTrackAppTable.groupId] = groupId
                it[ReleaseTrackAppTable.trackId] = trackId
                it[ReleaseTrackAppTable.appId] = appId
            }
        }
    }
    return response
}

suspend fun HttpClient.getReleaseTracks(
    groupId: String,
): HttpResponse {
    return get("/groups/${groupId}/release-tracks/list").assertSuccessStatus()
}

suspend fun HttpClient.putMilestone(
    groupId: String,
    trackId: String,
    milestoneId: String,
    apps: List<MilestoneAppInput>,
): HttpResponse {
    return put("/groups/${groupId}/release-tracks/${trackId}/milestones") {
        contentType(ContentType.Application.Json)
        setBody(MilestonePayload(milestoneId, apps))
    }.assertSuccessStatus()
}

suspend fun HttpClient.getMilestones(
    groupId: String,
    trackId: String,
): HttpResponse {
    return get("/groups/${groupId}/release-tracks/${trackId}/milestones/list").assertSuccessStatus()
}

suspend fun HttpClient.putMilestoneOverallQualityGate(
    groupId: String,
    trackId: String,
    milestoneId: String,
    targets: OverallQualityGateTargets,
): HttpResponse {
    return put("/groups/${groupId}/release-tracks/${trackId}/milestones/${milestoneId}/quality-gates/overall") {
        contentType(ContentType.Application.Json)
        setBody(targets)
    }.assertSuccessStatus()
}

suspend fun HttpClient.putMilestoneImpactQualityGate(
    groupId: String,
    trackId: String,
    milestoneId: String,
    targets: ImpactQualityGateTargets,
): HttpResponse {
    return put("/groups/${groupId}/release-tracks/${trackId}/milestones/${milestoneId}/quality-gates/impact") {
        contentType(ContentType.Application.Json)
        setBody(targets)
    }.assertSuccessStatus()
}

suspend fun HttpClient.getAppOverallQualityGate(
    groupId: String,
    appId: String,
): HttpResponse {
    return get("/groups/${groupId}/apps/${appId}/quality-gates/overall").assertSuccessStatus()
}

suspend fun HttpClient.putAppOverallQualityGate(
    groupId: String,
    appId: String,
    targets: AppOverallGateTargets,
): HttpResponse {
    return put("/groups/${groupId}/apps/${appId}/quality-gates/overall") {
        contentType(ContentType.Application.Json)
        setBody(targets)
    }.assertSuccessStatus()
}

suspend fun HttpClient.getAppImpactQualityGate(
    groupId: String,
    appId: String,
): HttpResponse {
    return get("/groups/${groupId}/apps/${appId}/quality-gates/impact").assertSuccessStatus()
}

suspend fun HttpClient.putAppImpactQualityGate(
    groupId: String,
    appId: String,
    targets: AppImpactGateTargets,
): HttpResponse {
    return put("/groups/${groupId}/apps/${appId}/quality-gates/impact") {
        contentType(ContentType.Application.Json)
        setBody(targets)
    }.assertSuccessStatus()
}

fun TestDetails.assertTestIsImpacted(data: List<Map<String, Any?>>) {
    assertTrue(
        data.any {
            it["testName"] == this.testName && it["testPath"] == this.path && it["impactStatus"] == TestImpactStatus.IMPACTED.name
        }, "Expected test [${this.testName}] to be impacted, but ${
            getImpactStatus(data) ?: "it was not found"
        } in response of impacted tests."
    )
}

fun TestDetails.assertTestIsNotImpacted(data: List<Map<String, Any?>>) {
    assertTrue(
        data.any {
            it["testName"] == this.testName && it["testPath"] == this.path && it["impactStatus"] == TestImpactStatus.NOT_IMPACTED.name
        }, "Expected test [${this.testName}] to be not impacted, but ${
            getImpactStatus(data) ?: "it was not found"
        } in response of impacted tests."
    )
}

fun TestDetails.assertTestHasUnknownImpact(data: List<Map<String, Any?>>) {
    assertTrue(
        data.any {
            it["testName"] == this.testName && it["testPath"] == this.path && it["impactStatus"] == TestImpactStatus.UNKNOWN_IMPACT.name
        }, "Expected test [${this.testName}] to have unknown impact, but ${
            getImpactStatus(data) ?: "it was not found"
        } in response of impacted tests."
    )
}

private fun TestDetails.getImpactStatus(data: List<Map<String, Any?>>): Any? =
    data.firstOrNull { it["testName"] == this.testName && it["testPath"] == this.path }?.get("impactStatus")

fun TestDetails.assertTestIsAbsent(data: List<Map<String, Any?>>) {
    assertTrue(
        data.none { it["testName"] == this.testName && it["testPath"] == this.path },
        "Expected test [${this.testName}] to be absent, but it was found with status ${getImpactStatus(data)}"
    )
}

fun TestDetails.assertImpactedMethodsEquals(data: List<Map<String, Any?>>, expected: Int) {
    val actual = data.firstOrNull { it["testName"] == this.testName && it["testPath"] == this.path }
    assertTrue(
        actual != null,
        "Expected test [${this.testName}] in response of impacted tests."
    )
    val count = (actual["impactedMethods"] as Number?)?.toInt() ?: 0
    assertEquals(
        expected,
        count,
        "Expected impactedMethods=$expected for [${this.testName}], got $count"
    )
}


fun SingleMethodPayload.assertMethodIsImpacted(data: List<Map<String, Any?>>) {
    assertTrue(
        data.any {
            it["name"] == this.name && it["className"] == this.classname
        },
        "Expected method [${this.classname}.${this.name}] to be impacted, but it was not found in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodIsNotImpacted(data: List<Map<String, Any?>>) {
    assertTrue(
        data.none {
            it["name"] == this.name && it["className"] == this.classname
        },
        "Expected method [${this.classname}.${this.name}] to be not impacted, but it was found in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodHasUnknownImpact(data: List<Map<String, Any?>>) {
    assertTrue(
        data.none {
            it["name"] == this.name && it["className"] == this.classname
        },
        "Expected method [${this.classname}.${this.name}] to be not impacted, but it was found in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodIsModified(data: List<Map<String, Any?>>) {
    val actual = data.find {
        it["name"] == this.name
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be modified, but it was not found in response of build changes."
    )
    assertTrue(
        actual["changeType"] == com.epam.drill.admin.metrics.views.ChangeType.MODIFIED.name,
        "Expected method [${this.classname}.${this.name}] to be modified, but it was marked as ${actual["changeType"]} in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodIsNew(data: List<Map<String, Any?>>) {
    val actual = data.find {
        it["name"] == this.name
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be new, but it was not found in response of build changes."
    )
    assertTrue(
        actual["changeType"] == com.epam.drill.admin.metrics.views.ChangeType.NEW.name,
        "Expected method [${this.classname}.${this.name}] to be new, but it was marked as ${actual["changeType"]} in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodIsEqual(data: List<Map<String, Any?>>) {
    val actual = data.find {
        it["name"] == this.name
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be equal, but it was not found in response of build changes."
    )
    assertTrue(
        actual["changeType"] == com.epam.drill.admin.metrics.views.ChangeType.EQUAL.name,
        "Expected method [${this.classname}.${this.name}] to be equal, but it was marked as ${actual["changeType"]} in response of build changes."
    )
}

fun SingleMethodPayload.assertMethodIsDeleted(data: List<Map<String, Any?>>) {
    val actual = data.find {
        it["name"] == this.name
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be deleted, but it was not found in response of build changes."
    )
    assertTrue(
        actual["changeType"] == com.epam.drill.admin.metrics.views.ChangeType.DELETED.name,
        "Expected method [${this.classname}.${this.name}] to be deleted, but it was marked as ${actual["changeType"]} in response of build changes."
    )
}

fun SingleMethodPayload.assertThatMethodIsCoveredBy(
    data: List<Map<String, Any?>>,
    expectedRate: Double,
    tolerance: Double = 0.01
) {
    val actual = data.find {
        it["name"] == this.name && it["className"] == this.classname
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be present in coverage data, but it was not found."
    )
    val actualCoveredProbes = actual["coveredProbes"] ?: 0
    val actualRate = (actualCoveredProbes as Int).toDouble() / this.probesCount

    assertTrue(
        kotlin.math.abs(actualRate - expectedRate) <= tolerance,
        "Expected method [${this.classname}.${this.name}] to have coverage rate of at least $expectedRate ± $tolerance, " +
                "but found $actualRate."
    )
}

fun SingleMethodPayload.assertThatMethodIsCovered(
    data: List<Map<String, Any?>>
) {
    val actual = data.find {
        it["name"] == this.name && it["className"] == this.classname
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be present in coverage data, but it was not found."
    )
    val actualCoveredProbes = (actual["coveredProbes"] ?: 0) as Int
    assertTrue(
        actualCoveredProbes > 0,
        "Expected method [${this.classname}.${this.name}] to be covered, but it has 0 covered probes."
    )
}

fun SingleMethodPayload.assertThatMethodIsNotCovered(
    data: List<Map<String, Any?>>
) {
    val actual = data.find {
        it["name"] == this.name && it["className"] == this.classname
    }
    assertTrue(
        actual != null,
        "Expected method [${this.classname}.${this.name}] to be present in coverage data, but it was not found."
    )
    val actualCoveredProbes = (actual["coveredProbes"] ?: 0) as Int
    assertTrue(
        actualCoveredProbes == 0,
        "Expected method [${this.classname}.${this.name}] to be not covered, but it has $actualCoveredProbes covered probes."
    )
}
