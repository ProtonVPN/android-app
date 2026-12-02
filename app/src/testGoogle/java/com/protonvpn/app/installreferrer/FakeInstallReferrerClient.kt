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

package com.protonvpn.app.installreferrer

import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.android.installreferrer.api.ReferrerDetails
import io.mockk.every
import io.mockk.mockk

/**
 * Fake Google Play install referrer client. Tests set [behavior] to script how Play responds.
 */
class FakeInstallReferrerClient : InstallReferrerClient() {

    sealed interface Behavior {
        data class Ok(val referrer: String?, val installBeginTimestampSeconds: Long) : Behavior
        data class SetupFailed(val responseCode: Int) : Behavior
        data object Disconnected : Behavior
        data class OkThenDisconnected(val ok: Ok) : Behavior
        data object ConnectThrows : Behavior
        data object ReadThrows : Behavior
        // The callback is not called until respond() is called.
        data object NoResponse : Behavior
    }

    var behavior: Behavior = Behavior.SetupFailed(InstallReferrerResponse.SERVICE_UNAVAILABLE)

    var startConnectionCount = 0
        private set
    var endConnectionCount = 0
        private set

    private var pendingListener: InstallReferrerStateListener? = null
    private var currentOk: Behavior.Ok? = null

    override fun startConnection(listener: InstallReferrerStateListener) {
        ++startConnectionCount
        when (val b = behavior) {
            is Behavior.Ok -> respondOk(listener, b)
            is Behavior.SetupFailed -> listener.onInstallReferrerSetupFinished(b.responseCode)
            Behavior.Disconnected -> listener.onInstallReferrerServiceDisconnected()
            is Behavior.OkThenDisconnected -> {
                respondOk(listener, b.ok)
                listener.onInstallReferrerServiceDisconnected()
            }
            Behavior.ConnectThrows -> throw SecurityException("Not allowed to bind")
            Behavior.ReadThrows -> listener.onInstallReferrerSetupFinished(InstallReferrerResponse.OK)
            Behavior.NoResponse -> pendingListener = listener
        }
    }

    /** Answers a connection started with [Behavior.NoResponse]. */
    fun respond(ok: Behavior.Ok) {
        behavior = ok
        val listener = requireNotNull(pendingListener) { "No pending connection" }
        pendingListener = null
        respondOk(listener, ok)
    }

    override fun getInstallReferrer(): ReferrerDetails {
        if (behavior == Behavior.ReadThrows) throw IllegalStateException("Not connected")
        val ok = requireNotNull(currentOk)
        return mockk {
            every { installReferrer } returns ok.referrer
            every { installBeginTimestampSeconds } returns ok.installBeginTimestampSeconds
        }
    }

    override fun endConnection() {
        ++endConnectionCount
    }

    override fun isReady(): Boolean = false

    private fun respondOk(listener: InstallReferrerStateListener, ok: Behavior.Ok) {
        currentOk = ok
        listener.onInstallReferrerSetupFinished(InstallReferrerResponse.OK)
    }
}
