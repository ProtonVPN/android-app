/*
 * Copyright (c) 2026 Proton AG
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

package com.protonvpn.android.installreferrer.usecases

import android.content.Context
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.protonvpn.android.concurrency.VpnDispatcherProvider
import com.protonvpn.android.installreferrer.InstallReferrer
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume

@Reusable
class FetchInstallReferrer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dispatcherProvider: VpnDispatcherProvider,
) {

    /**
     * Fetches the install referrer from Google Play. Returns null on any error.
     */
    suspend operator fun invoke(): InstallReferrer? = withContext(dispatcherProvider.Io) {
        val client = InstallReferrerClient.newBuilder(context).build()
        try {
            if (awaitSetup(client)) {
                // Play's callbacks run on the main thread. Read the referrer (a blocking binder call) here instead,
                // on the IO dispatcher.
                readInstallReferrer(client)
            } else {
                null
            }
        } finally {
            endConnection(client)
        }
    }

    /** Connects to the Play service, returns true if the connection is ready. */
    private suspend fun awaitSetup(client: InstallReferrerClient): Boolean =
        suspendCancellableCoroutine { continuation ->
            fun finish(isReady: Boolean) {
                if (continuation.isActive) continuation.resume(isReady)
            }

            try {
                client.startConnection(object : InstallReferrerStateListener {

                    override fun onInstallReferrerSetupFinished(responseCode: Int) {
                        if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                            finish(true)
                        } else {
                            logFetchingInstallReferrerIssue(reason = "Response code $responseCode")
                            finish(false)
                        }
                    }

                    override fun onInstallReferrerServiceDisconnected() {
                        logFetchingInstallReferrerIssue(reason = "Service disconnected")
                        finish(false)
                    }
                })
            } catch (e: Exception) {
                logFetchingInstallReferrerIssue(reason = "Failed to connect: $e")
                finish(false)
            }
        }

    private fun readInstallReferrer(client: InstallReferrerClient): InstallReferrer? =
        try {
            val details = client.installReferrer
            val referrer: String? = details.installReferrer
            if (referrer == null) {
                logFetchingInstallReferrerIssue(reason = "Null referrer")
                null
            } else {
                InstallReferrer(
                    referrer = referrer,
                    installBeginTimestampSeconds = details.installBeginTimestampSeconds.takeIf { it > 0 },
                )
            }
        } catch (e: Exception) {
            logFetchingInstallReferrerIssue(reason = "Failed to read referrer: $e")
            null
        }

    private fun endConnection(client: InstallReferrerClient) {
        try {
            client.endConnection()
        } catch (e: Exception) {
            logFetchingInstallReferrerIssue(reason = "Failed to end connection: $e")
        }
    }

    private fun logFetchingInstallReferrerIssue(reason: String) {
        ProtonLogger.logCustom(
            category = LogCategory.APP,
            message = "Cannot fetch install referrer: $reason",
        )
    }
}
