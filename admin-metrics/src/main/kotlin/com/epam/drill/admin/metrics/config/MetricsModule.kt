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
package com.epam.drill.admin.metrics.config

import com.epam.drill.admin.config.repository.AppQualityGateRepository
import com.epam.drill.admin.config.repository.MilestoneRepository
import com.epam.drill.admin.config.repository.MilestoneQualityGateRepository
import com.epam.drill.admin.metrics.job.DeleteMetricsDataJob
import com.epam.drill.admin.metrics.job.MetricsDataRetentionPolicyJob
import com.epam.drill.admin.metrics.repository.BuildMetricsRepository
import com.epam.drill.admin.metrics.repository.MilestoneMetricsRepository
import com.epam.drill.admin.metrics.repository.ReleaseTrackMetricsRepository
import com.epam.drill.admin.metrics.repository.TestMetricsRepository
import com.epam.drill.admin.metrics.repository.impl.BuildMetricsRepositoryImpl
import com.epam.drill.admin.metrics.repository.impl.MilestoneMetricsRepositoryImpl
import com.epam.drill.admin.metrics.repository.impl.ReleaseTrackMetricsRepositoryImpl
import com.epam.drill.admin.metrics.repository.impl.TestMetricsRepositoryImpl
import com.epam.drill.admin.metrics.service.AppsMetricsService
import com.epam.drill.admin.metrics.service.ReleaseTrackMetricsService
import com.epam.drill.admin.metrics.service.TestMetricsService
import com.epam.drill.admin.metrics.service.impl.AppsMetricsServiceImpl
import com.epam.drill.admin.metrics.service.impl.ReleaseTrackMetricsServiceImpl
import com.epam.drill.admin.metrics.service.impl.TestMetricsServiceImpl
import io.ktor.server.application.*
import io.ktor.server.config.*
import org.kodein.di.DI
import org.kodein.di.bind
import org.kodein.di.instance
import org.kodein.di.singleton

val metricsDIModule
    get() = DI.Module("metricsServices") {
        bind<BuildMetricsRepository>() with singleton {
            BuildMetricsRepositoryImpl()
        }
        bind<TestMetricsRepository>() with singleton {
            TestMetricsRepositoryImpl()
        }
        bind<MilestoneMetricsRepository>() with singleton {
            MilestoneMetricsRepositoryImpl()
        }
        bind<ReleaseTrackMetricsRepository>() with singleton {
            ReleaseTrackMetricsRepositoryImpl()
        }
        bind<AppsMetricsService>() with singleton {
            val drillConfig: ApplicationConfig = instance<Application>().environment.config.config("drill")
            AppsMetricsServiceImpl(
                buildMetricsRepository = instance(),
                testMetricsRepository = instance(),
                metricsServiceUiLinksConfig = MetricsServiceUiLinksConfig(drillConfig.config("metrics.ui")),
                metricsConfig = MetricsConfig(drillConfig.config("metrics")),
                etlService = instance(),
            )
        }
        bind<TestMetricsService>() with singleton {
            val drillConfig: ApplicationConfig = instance<Application>().environment.config.config("drill")
            TestMetricsServiceImpl(
                buildMetricsRepository = instance(),
                testMetricsRepository = instance(),
                metricsConfig = MetricsConfig(drillConfig.config("metrics")),
            )
        }
        bind<ReleaseTrackMetricsService>() with singleton {
            val drillConfig: ApplicationConfig = instance<Application>().environment.config.config("drill")
            ReleaseTrackMetricsServiceImpl(
                milestoneMetricsRepository = instance(),
                milestoneQualityGateRepository = instance<MilestoneQualityGateRepository>(),
                appQualityGateRepository = instance<AppQualityGateRepository>(),
                milestoneRepository = instance<MilestoneRepository>(),
                metricsConfig = MetricsConfig(drillConfig.config("metrics")),
            )
        }
        bind<MetricsDataRetentionPolicyJob>() with singleton {
            MetricsDataRetentionPolicyJob(
                buildMetricsRepository = instance(),
                testMetricsRepository = instance(),
                settingsService = instance(),
            )
        }
        bind<DeleteMetricsDataJob>() with singleton {
            DeleteMetricsDataJob(
                buildMetricsRepository = instance(),
                testMetricsRepository = instance(),
                etlService = instance(),
            )
        }
    }
