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
package com.epam.drill.admin.writer.rawdata.route

import com.epam.drill.admin.common.principal.User
import com.epam.drill.admin.common.route.ok
import com.epam.drill.admin.writer.rawdata.route.payload.ExclusionRulePayload
import com.epam.drill.admin.writer.rawdata.service.DataManagementService
import com.epam.drill.admin.writer.rawdata.service.RawMethodBrowseService
import io.ktor.resources.Resource
import io.ktor.server.auth.principal
import io.ktor.server.resources.delete
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.resources.put
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI
import kotlin.getValue

@Resource("/groups")
class Groups() {
    @Resource("/{groupId}")
    class Id(val parent: Groups, val groupId: String) {
        @Resource("/apps")
        class Apps(val parent: Groups.Id) {
            @Resource("/{appId}")
            class Id(val parent: Apps, val appId: String) {
                @Resource("/builds")
                class Builds(val parent: Apps.Id) {
                    @Resource("/{buildId}")
                    class Id(val parent: Builds, val buildId: String) {
                        @Resource("/raw-methods")
                        class RawMethods(val parent: Id) {
                            @Resource("/tree")
                            class Tree(val parent: RawMethods)

                            @Resource("/methods")
                            class Methods(
                                val parent: RawMethods,
                                val className: String,
                                val page: Int = 1,
                                val pageSize: Int = 100,
                            )
                        }
                    }
                }
                @Resource("exclusion-rules")
                class ExclusionRules(val parent: Apps.Id, val page: Int = 1, val pageSize: Int = 20)
            }
        }
        @Resource("/tests")
        class Tests(val parent: Groups.Id) {

            @Resource("/{testProjectId}")
            class Id(val parent: Tests, val testProjectId: String) {
                @Resource("/sessions")
                class Sessions(val parent: Tests.Id) {
                    @Resource("/{testSessionId}")
                    class Id(val parent: Sessions, val testSessionId: String)
                }
            }
            @Deprecated("Use /{testProjectId}/sessions instead")
            @Resource("/sessions")
            class Sessions(val parent: Tests) {
                @Resource("/{testSessionId}")
                class Id(val parent: Sessions, val testSessionId: String)
            }
        }
    }
}

@Resource("method-ignore-rules")
class MethodIgnoreRulesRoute(
    val groupId: String? = null,
    val appId: String? = null,
    val page: Int = 1,
    val pageSize: Int = 20,
) {
    @Resource("/{id}")
    class Id(val parent: MethodIgnoreRulesRoute, val id: Int)
}

/** Browse method ignore rules and raw-method hierarchy (USER + ADMIN). */
fun Route.legacyDataManagementReadRoutes() {
    route("/data-management") {
        legacyGetMethodIgnoreRules()
        legacyGetExclusionRules()
        legacyGetRawMethodTree()
        legacyGetRawMethods()
    }
}

/** Create/delete/sync method ignore rules (ADMIN). */
fun Route.legacyDataManagementWriteRoutes() {
    route("/data-management") {
        legacyPutExclusionRules()
        legacyPostMethodIgnoreRules()
        legacyDeleteMethodIgnoreRule()
        legacyDeleteGroupData()
        legacyDeleteAppData()
        legacyDeleteBuildData()
        legacyDeleteTestProjectData()
        legacyDeleteTestSessionData()
    }
}

fun Route.legacyDeleteGroupData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.Id> { params ->
        dataManagementService.deleteGroupData(
            groupId = params.groupId,
            user = call.principal<User>()
        )
        call.ok("Group data deleted successfully")
    }
}

fun Route.legacyDeleteAppData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.Id.Apps.Id> { params ->
        dataManagementService.deleteAppData(
            groupId = params.parent.parent.groupId,
            appId = params.appId,
            user = call.principal<User>()
        )
        call.ok("App data deleted successfully")
    }
}

fun Route.legacyDeleteBuildData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.Id.Apps.Id.Builds.Id> { params ->
        dataManagementService.deleteBuildData(
            groupId = params.parent.parent.parent.parent.groupId,
            appId = params.parent.parent.appId,
            buildId = params.buildId,
            user = call.principal<User>()
        )
        call.ok("Build data deleted successfully")
    }
}

fun Route.legacyDeleteTestProjectData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.Id.Tests.Id> { params ->
        dataManagementService.deleteTestProjectData(
            groupId = params.parent.parent.groupId,
            testProjectId = params.testProjectId,
            user = call.principal<User>()
        )
        call.ok("Test project data deleted successfully")
    }
}

fun Route.legacyDeleteTestSessionData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.Id.Tests.Id.Sessions.Id> { params ->
        dataManagementService.deleteTestSessionData(
            groupId = params.parent.parent.parent.parent.groupId,
            testProjectId = params.parent.parent.testProjectId,
            testSessionId = params.testSessionId,
            user = call.principal<User>()
        )
        call.ok("Test session data deleted successfully")
    }

    delete<Groups.Id.Tests.Sessions.Id> { params ->
        dataManagementService.deleteTestSessionData(
            groupId = params.parent.parent.parent.groupId,
            testProjectId = null,
            testSessionId = params.testSessionId,
            user = call.principal<User>()
        )
        call.ok("Test session data deleted successfully")
    }
}

@Deprecated("Use PUT /data-management/groups/{groupId}/apps/{appId}/exclusion-rules instead")
fun Route.legacyPostMethodIgnoreRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    post<MethodIgnoreRulesRoute> {
        dataManagementService.saveMethodIgnoreRule(call.decompressAndReceive())
        call.ok("Method ignore rule saved")
    }
}

fun Route.legacyPutExclusionRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    put<Groups.Id.Apps.Id.ExclusionRules> { params ->
        val groupId = params.parent.parent.parent.groupId
        val appId = params.parent.appId
        val rules = call.decompressAndReceive<List<ExclusionRulePayload>>()
        dataManagementService.syncExclusionRules(groupId, appId, rules)
        call.ok("Method exclusion rules updated")
    }
}

fun Route.legacyGetExclusionRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    get<Groups.Id.Apps.Id.ExclusionRules> { params ->
        call.ok(
            dataManagementService.getExclusionRules(
                params.parent.parent.parent.groupId,
                params.parent.appId
            )
        )
    }
}

@Deprecated("Use GET /data-management/groups/{groupId}/apps/{appId}/exclusion-rules instead")
fun Route.legacyGetMethodIgnoreRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    get<MethodIgnoreRulesRoute> { params ->
        val groupId = requireNotNull(params.groupId) { "Query parameter 'groupId' is required" }
        val appId = requireNotNull(params.appId) { "Query parameter 'appId' is required" }
        call.ok(
            dataManagementService.getAllMethodIgnoreRules(
                groupId,
                appId,
                params.page,
                params.pageSize,
            )
        )
    }
}

@Deprecated("Use PUT /data-management/method-ignore-rules instead")
fun Route.legacyDeleteMethodIgnoreRule() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<MethodIgnoreRulesRoute.Id> { params ->
        val groupId = requireNotNull(params.parent.groupId) { "Query parameter 'groupId' is required" }
        val appId = requireNotNull(params.parent.appId) { "Query parameter 'appId' is required" }
        dataManagementService.deleteMethodIgnoreRuleById(groupId, appId, params.id)
        call.ok("Method ignore rule deleted")
    }
}

fun Route.legacyGetRawMethodTree() {
    val service by closestDI().instance<RawMethodBrowseService>()

    get<Groups.Id.Apps.Id.Builds.Id.RawMethods.Tree> { params ->
        val build = params.parent.parent
        call.ok(
            service.getTree(
                build.parent.parent.parent.parent.groupId,
                build.parent.parent.appId,
                build.buildId,
            )
        )
    }
}

fun Route.legacyGetRawMethods() {
    val service by closestDI().instance<RawMethodBrowseService>()

    get<Groups.Id.Apps.Id.Builds.Id.RawMethods.Methods> { params ->
        val build = params.parent.parent
        call.ok(
            service.getMethods(
                build.parent.parent.parent.parent.groupId,
                build.parent.parent.appId,
                build.buildId,
                params.className,
                params.page,
                params.pageSize,
            )
        )
    }
}
