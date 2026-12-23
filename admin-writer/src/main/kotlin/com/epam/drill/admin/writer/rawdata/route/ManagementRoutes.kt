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
import com.epam.drill.admin.common.route.Apps
import com.epam.drill.admin.common.route.Builds
import com.epam.drill.admin.common.route.Groups
import com.epam.drill.admin.common.route.TestProjects
import com.epam.drill.admin.common.route.TestSessions
import com.epam.drill.admin.common.route.ok
import com.epam.drill.admin.writer.rawdata.route.payload.ExclusionRulePayload
import com.epam.drill.admin.writer.rawdata.service.DataManagementService
import com.epam.drill.admin.writer.rawdata.service.RawMethodBrowseService
import com.epam.drill.admin.writer.rawdata.service.SettingsService
import io.ktor.resources.Resource
import io.ktor.server.auth.principal
import io.ktor.server.resources.delete
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.resources.put
import io.ktor.server.routing.Route
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI
import kotlin.getValue

@Resource("/settings")
class Settings(val parent: Groups.GroupId)

@Resource("/raw-methods")
class RawMethods(val parent: Builds.BuildId) {
    @Resource("/tree")
    class Tree(val parent: RawMethods)

    @Resource("/list")
    class List(
        val parent: RawMethods,
        val className: String,
        val page: Int = 1,
        val pageSize: Int = 100,
    )
}

@Resource("/exclusion-rules")
class ExclusionRules(val parent: Apps.AppId, val page: Int = 1, val pageSize: Int = 20)

fun Route.dataManagementReadRoutes() {
    getExclusionRules()
    getRawMethods()
    getGroupSettings()
}

fun Route.dataManagementWriteRoutes() {
    deleteGroupData()
    deleteAppData()
    deleteBuildData()
    deleteTestProjectData()
    deleteTestSessionData()
    putExclusionRules()
    putGroupSettings()
    deleteGroupSettings()
}

fun Route.deleteGroupData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Groups.GroupId> { params ->
        dataManagementService.deleteGroupData(
            groupId = params.groupId,
            user = call.principal<User>()
        )
        call.ok("Group data deleted successfully")
    }
}

fun Route.deleteAppData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Apps.AppId> { params ->
        dataManagementService.deleteAppData(
            groupId = params.parent.parent.groupId,
            appId = params.appId,
            user = call.principal<User>()
        )
        call.ok("App data deleted successfully")
    }
}

fun Route.deleteBuildData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<Builds.BuildId> { params ->
        dataManagementService.deleteBuildData(
            groupId = params.parent.parent.parent.parent.groupId,
            appId = params.parent.parent.appId,
            buildId = params.buildId,
            user = call.principal<User>()
        )
        call.ok("Build data deleted successfully")
    }
}

fun Route.deleteTestProjectData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<TestProjects.TestProjectId> { params ->
        dataManagementService.deleteTestProjectData(
            groupId = params.parent.parent.groupId,
            testProjectId = params.testProjectId,
            user = call.principal<User>()
        )
        call.ok("Test project data deleted successfully")
    }
}

fun Route.deleteTestSessionData() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    delete<TestSessions.TestSessionId> { params ->
        dataManagementService.deleteTestSessionData(
            groupId = params.groupId,
            testProjectId = params.testProjectId,
            testSessionId = params.testSessionId,
            user = call.principal<User>()
        )
        call.ok("Test session data deleted successfully")
    }
}

@Deprecated("Use PUT /data-management/groups/{groupId}/apps/{appId}/exclusion-rules instead")
fun Route.postMethodIgnoreRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    post<MethodIgnoreRulesRoute> {
        dataManagementService.saveMethodIgnoreRule(call.decompressAndReceive())
        call.ok("Method ignore rule saved")
    }
}

fun Route.putExclusionRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    put<ExclusionRules> { params ->
        val groupId = params.parent.parent.parent.groupId
        val appId = params.parent.appId
        val rules = call.decompressAndReceive<List<ExclusionRulePayload>>()
        dataManagementService.syncExclusionRules(groupId, appId, rules)
        call.ok("Method exclusion rules updated")
    }
}

fun Route.getExclusionRules() {
    val dataManagementService by closestDI().instance<DataManagementService>()

    get<ExclusionRules> { params ->
        call.ok(
            dataManagementService.getExclusionRules(
                params.parent.parent.parent.groupId,
                params.parent.appId
            )
        )
    }
}

fun Route.getRawMethods() {
    val service by closestDI().instance<RawMethodBrowseService>()

    get<RawMethods.List> { params ->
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

    get<RawMethods.Tree> { params ->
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

fun Route.getGroupSettings() {
    val settingsService by closestDI().instance<SettingsService>()

    get<Settings> { params ->
        val groupSettingsView = settingsService.getGroupSettings(params.parent.groupId)
        call.ok(groupSettingsView)
    }
}

fun Route.putGroupSettings() {
    val settingsService by closestDI().instance<SettingsService>()

    put<Settings> { params ->
        settingsService.saveGroupSettings(params.parent.groupId, call.decompressAndReceive())
        call.ok("Group settings saved")
    }
}

fun Route.deleteGroupSettings() {
    val settingsService by closestDI().instance<SettingsService>()

    delete<Settings> { params ->
        settingsService.clearGroupSettings(params.parent.groupId)
        call.ok("Group settings cleared")
    }
}