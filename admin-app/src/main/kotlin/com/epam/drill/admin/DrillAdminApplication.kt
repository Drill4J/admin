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
package com.epam.drill.admin

import com.epam.drill.admin.auth.config.*
import com.epam.drill.admin.common.principal.Role
import com.epam.drill.admin.auth.route.*
import com.epam.drill.admin.common.principal.User
import com.epam.drill.admin.config.dataSourceDIModule
import com.epam.drill.admin.metrics.route.legacyMetricsRoutes
import com.epam.drill.admin.common.route.commonStatusPages
import com.epam.drill.admin.common.scheduler.DrillScheduler
import com.epam.drill.admin.config.SchedulerConfig
import com.epam.drill.admin.config.monitoringDIModule
import com.epam.drill.admin.config.schedulerDIModule
import com.epam.drill.admin.metrics.config.etlDIModule
import com.epam.drill.admin.etl.route.etlManagementReadRoutes
import com.epam.drill.admin.etl.route.etlManagementWriteRoutes
import com.epam.drill.admin.metrics.config.*
import com.epam.drill.admin.config.*
import com.epam.drill.admin.config.route.configRoutes
import com.epam.drill.admin.metrics.route.appsRoutes
import com.epam.drill.admin.metrics.route.groupRoutes
import com.epam.drill.admin.metrics.route.releaseTracksRoutes
import com.epam.drill.admin.metrics.route.testsRoutes
import com.epam.drill.admin.route.rootRoute
import com.epam.drill.admin.route.uiConfigRoute
import com.epam.drill.admin.writer.rawdata.config.RawDataWriterDatabaseConfig
import com.epam.drill.admin.writer.rawdata.config.rawDataRetentionPolicyJob
import com.epam.drill.admin.writer.rawdata.config.buildFinalizationRetryJob
import com.epam.drill.admin.writer.rawdata.config.buildFinalizationRetryTrigger
import com.epam.drill.admin.writer.rawdata.config.BuildValidationConfig
import com.epam.drill.admin.writer.rawdata.config.rawDataDIModule
import com.epam.drill.admin.writer.rawdata.route.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.serialization.kotlinx.protobuf.*
import io.ktor.server.application.*
import io.ktor.server.application.call
import io.ktor.server.auth.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.compression.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.metrics.micrometer.*
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.request.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import io.micrometer.prometheus.PrometheusMeterRegistry
import mu.KotlinLogging
import org.kodein.di.allInstances
import org.kodein.di.instance
import org.kodein.di.ktor.closestDI
import org.kodein.di.ktor.di
import javax.sql.DataSource

private val logger = KotlinLogging.logger {}
private val loggingIgnorePaths = setOf("/metrics", "/swagger")

fun Application.module() {
    val oauth2Enabled = oauth2Enabled
    val simpleAuthEnabled = simpleAuthEnabled
    di {
        import(monitoringDIModule)
        import(dataSourceDIModule)
        import(schedulerDIModule)
        import(jwtServicesDIModule)
        import(apiKeyServicesDIModule)
        if (simpleAuthEnabled) import(simpleAuthDIModule)
        if (oauth2Enabled) import(oauthDIModule)
        import(authConfigDIModule)
        import(rawDataDIModule)
        import(metricsDIModule)
        import(etlDIModule)
        import(configDIModule)
    }
    initDB()
    initScheduler()
    installPlugins()
    install(StatusPages) {
        authStatusPages()
        if (oauth2Enabled) oauthStatusPages()
        defaultStatusPages()
        commonStatusPages()
    }
    val di = closestDI()
    install(Authentication) {
        configureJwtAuthentication(di)
        configureApiKeyAuthentication(di)
        if (oauth2Enabled) configureOAuthAuthentication(di)
        roleBasedAuthentication()
    }
    shutdownCloseableServices()
    routing {
        rootRoute()
        swaggerUI(path = "swagger", swaggerFile = "openapi.yml")
        metricsRoute()
        if (oauth2Enabled) configureOAuthRoutes()
        route("/api") {
            //UI
            uiConfigRoute()

            //Auth
            if (simpleAuthEnabled) simpleAuthenticationRoutes()
            signOutRoute()
            authenticate("jwt") {
                userProfileRoutes()
                userApiKeyRoutes()
            }

            //Admin
            authenticate("jwt", "api-key") {
                tryApiKeyRoute()
                withRole(Role.ADMIN) {
                    userManagementRoutes()
                    apiKeyManagementRoutes()
                }
            }

            //Data Management
            authenticate("jwt", "api-key") {
                withRole(Role.USER, Role.ADMIN) {
                    dataManagementReadRoutes()
                    legacyDataManagementReadRoutes()
                    legacySettingsReadRoutes()
                }
                withRole(Role.ADMIN) {
                    dataManagementWriteRoutes()
                    legacyDataManagementWriteRoutes()
                    legacySettingsWriteRoutes()
                }
            }

            //Metrics
            authenticate("jwt", "api-key") {
                legacyMetricsRoutes()
                groupRoutes()
                appsRoutes()
                testsRoutes()
                releaseTracksRoutes()
                withRole(Role.USER, Role.ADMIN) {
                    configRoutes()
                }
                withRole(Role.USER, Role.ADMIN) {
                    route("/metrics") {
                        etlManagementReadRoutes()
                    }
                }
                withRole(Role.ADMIN) {
                    route("/metrics") {
                        etlManagementWriteRoutes()
                    }
                }
            }

            //Data Ingest
            authenticate("api-key") {
                withRole(Role.USER, Role.ADMIN) {
                    intercept(ApplicationCallPipeline.Call) {
                        call.response.header("drill-internal", "true")
                        proceed()
                    }
                    dataIngestRoutes()
                }
            }
        }
    }
}

private fun Application.installPlugins() {
    install(CallLogging) {
        filter { call ->
            val path = call.request.path()
            loggingIgnorePaths.none { path.startsWith(it) }
        }
        format { call ->
            val status = call.response.status()
            val httpMethod = call.request.httpMethod.value
            val path = call.request.path()
            val time = call.processingTimeMillis()
            val user = call.principal<User>()
            val ip = call.request.origin.remoteHost
            "$status: $httpMethod - $path in ${time}ms (user: ${user?.username}, ip: $ip)"
        }
    }
    install(Resources)

    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        })
        protobuf()
    }
    install(Compression) {
        gzip()
        deflate()
    }

    install(CORS) {
        anyHost()
        allowCredentials = true
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        exposeHeader(HttpHeaders.Authorization)
        exposeHeader(HttpHeaders.ContentType)
    }

    val meterRegistry by closestDI().instance<MeterRegistry>()
    install(MicrometerMetrics) {
        registry = meterRegistry
    }
}

private fun StatusPagesConfig.defaultStatusPages() {
    exception<Throwable> { call, cause ->
        logger.error(cause) { "Failed to process the request ${call.request.path()}" }
        call.respond(HttpStatusCode.InternalServerError, "Internal Server Error")
    }
}

private fun Application.initDB() {
    val dataSource by closestDI().instance<DataSource>()
    val metricsDataSource by closestDI().instance<DataSource>(tag = "metrics")

    AuthDatabaseConfig.init(dataSource)
    RawDataWriterDatabaseConfig.init(dataSource)
    MetricsDatabaseConfig.init(metricsDataSource, defaultMaxAttempts = 1)
    ConfigDatabaseConfig.init(metricsDataSource)
}

private fun Application.initScheduler() {
    val dataSource by closestDI().instance<DataSource>()
    val schedulerConfig by closestDI().instance<SchedulerConfig>()
    val scheduler by closestDI().instance<DrillScheduler>()
    val buildValidationConfig by closestDI().instance<BuildValidationConfig>()

    scheduler.init(KodeinJobFactory(closestDI()), dataSource)
    monitor.subscribe(ApplicationStopped) {
        scheduler.shutdown()
    }
    scheduler.start()
    scheduler.scheduleJob(incrementalRunEtlJob, schedulerConfig.incrementalRunEtlTrigger)
    scheduler.scheduleJob(runIdleEtlJobsJob, schedulerConfig.runIdleEtlJobsTrigger)
    scheduler.scheduleJob(rawDataRetentionPolicyJob, schedulerConfig.getRetentionPoliciesTrigger("rawDataRetentionPolicyTrigger"))
    scheduler.scheduleJob(metricsDataRetentionPolicyJob, schedulerConfig.getRetentionPoliciesTrigger("metricsRetentionPolicyTrigger"))
    scheduler.scheduleJob(buildFinalizationRetryJob, buildFinalizationRetryTrigger(buildValidationConfig.retryJobCron))
    scheduler.addJob(deleteMetricsDataJob)
}

val Application.oauth2Enabled: Boolean
    get() = environment.config.config("drill.auth.oauth2")
        .propertyOrNull("enabled")?.getString()?.toBoolean() ?: false

val Application.simpleAuthEnabled: Boolean
    get() = environment.config.config("drill.auth.simple")
        .propertyOrNull("enabled")?.getString()?.toBoolean() ?: false

val Application.jsCoverageConverterAddress: String
    get() = environment.config.config("drill.rawData")
        .propertyOrNull("jsCoverageConverterAddress")
        ?.getString()
        ?.takeIf { it.isNotBlank() }
        ?: "http://localhost:8092" // TODO think of default

private fun Application.shutdownCloseableServices() {
    val closableComponents: List<AutoCloseable> by closestDI().allInstances()

    monitor.subscribe(ApplicationStopping) {
        runBlocking {
            closableComponents.map {
                async {
                    it.close()
                }
            }.awaitAll()
        }
    }
}

private fun Route.metricsRoute() {
    val meterRegistry by closestDI().instance<PrometheusMeterRegistry>()
    get("/metrics") {
        call.respondText(meterRegistry.scrape(), ContentType.Text.Plain.withCharset(Charsets.UTF_8))
    }
}