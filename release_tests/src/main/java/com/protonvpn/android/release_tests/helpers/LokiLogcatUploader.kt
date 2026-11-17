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

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.protonvpn.android.release_tests.BuildConfig
import com.protonvpn.android.release_tests.data.LokiConfig
import kotlinx.coroutines.runBlocking
import me.proton.core.test.performance.client.LokiApi
import me.proton.core.test.performance.client.LokiClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import me.proton.core.test.performance.BuildConfig as PerformanceBuildConfig

/**
 * Uploads the app's logs from logcat to Loki.
 *
 * Replaces Proton Core's MeasurementProfile.pushLogcatLogs()/clearLogcatLogs(): Core runs logcat in
 * the test process, which only sees logs of its own app. The app under test runs in a separate
 * process, so logcat is run through UiAutomation (as the shell user) instead.
 *
 * The labels and metadata match those of Core's measurements, logs are correlated with metrics by
 * the "id" metadata (LokiConfig.logsId).
 */
@RequiresApi(Build.VERSION_CODES.O)
object LokiLogcatUploader {

    private const val LOG_TAG = "ProtonLogger"

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private val lokiApi: LokiApi by lazy {
        // LokiClient reads its configuration from MeasurementConfig, make sure it's initialized.
        LokiConfig.measurementConfig
        LokiClient.createRetrofitClient().create(LokiApi::class.java)
    }

    fun clearLogcat() {
        device.executeShellCommand("logcat -c")
    }

    fun pushLogcatLogs(workflowName: String) {
        val logs = readLogcat()
        assertTrue("No $LOG_TAG logs found in logcat", logs.isNotEmpty())

        // The target context is the app under test, see ReleaseTestsRunner.
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val labels = JSONObject(
            mapOf(
                "workflow" to workflowName,
                "build_type" to PerformanceBuildConfig.BUILD_TYPE,
                "product" to appContext.packageName,
                "platform" to "android",
                "os_version" to "android ${Build.VERSION.RELEASE}",
                "device_model" to (Build.MODEL ?: "unknown"),
            )
        )
        val appVersion = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
        val metadata = JSONObject(
            mapOf(
                "app_version" to (appVersion ?: ""),
                "build_commit_sha1" to BuildConfig.CI_COMMIT_SHORT_SHA,
                "environment" to LokiConfig.ENVIRONMENT,
                "run_id" to PerformanceBuildConfig.CI_RUN_ID,
                "id" to LokiConfig.logsId,
            )
        )
        val values = JSONArray()
        logs.forEach { (timestampNs, message) ->
            values.put(JSONArray().put(timestampNs).put(message).put(metadata))
        }
        val payload = JSONObject().put(
            "streams",
            JSONArray().put(JSONObject().put("stream", labels).put("values", values))
        )
        Log.d(TAG, "Pushing ${logs.size} log lines with labels: $labels, metadata: $metadata")

        val response = runBlocking {
            lokiApi.pushLokiEntry(payload.toString().toRequestBody("application/json".toMediaType()))
        }
        assertTrue("Failed to push logs to Loki, response code: ${response.code()}", response.isSuccessful)
    }

    // Returns pairs of (timestamp in nanoseconds, message).
    private fun readLogcat(): List<Pair<String, String>> =
        device.executeShellCommand("logcat -d -v epoch,printable,UTC,usec -s $LOG_TAG")
            .lineSequence()
            .mapNotNull { line ->
                // Line format: "1731852000.123456  1234  1234 D ProtonLogger: message"
                val message = line.substringAfter("$LOG_TAG: ", missingDelimiterValue = "")
                if (message.isEmpty()) return@mapNotNull null
                val timestampUs = line.trim().substringBefore(' ').replace(".", "")
                "${timestampUs}000" to message
            }
            .toList()

    private const val TAG = "LokiLogcatUploader"
}
