/*
 * Copyright (c) 2026. Proton AG
 *
 * This file is part of ProtonVPN.
 *
 * ProtonVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * ProtonVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with ProtonVPN.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.protonvpn.android.release_tests.helpers

import android.os.Build
import androidx.annotation.RequiresApi
import com.protonvpn.android.release_tests.data.LokiConfig
import me.proton.core.test.performance.MeasurementProfile
import me.proton.core.test.performance.MeasurementRule

/**
 * Creates measurement profiles for SLI tests and uploads the app's logs for the measured workflow.
 *
 * Call setupProfile() in the test and uploadLogsAndClearLogcat() in its @After method.
 */
@RequiresApi(Build.VERSION_CODES.O)
class SliProfiles(measurementRule: MeasurementRule) {

    private val measurementContext = measurementRule.measurementContext(LokiConfig.measurementConfig)

    // Core's MeasurementProfile doesn't expose the workflow name, it's needed for uploading logs.
    private var workflowName: String? = null

    fun setupProfile(workflow: String, serviceLevelIndicator: String): MeasurementProfile {
        workflowName = workflow
        return measurementContext
            .setWorkflow(workflow)
            .setServiceLevelIndicator(serviceLevelIndicator)
            .setLogcatFilter(LokiConfig.logcatFilter)
    }

    /**
     * Uploads logs if a profile has been set up. Logcat is always cleared, even if the upload fails.
     */
    fun uploadLogsAndClearLogcat() {
        try {
            workflowName?.let { LokiLogcatUploader.pushLogcatLogs(it) }
        } finally {
            LokiLogcatUploader.clearLogcat()
        }
    }
}
