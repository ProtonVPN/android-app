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

import com.protonvpn.android.installreferrer.InstallReferrer
import com.protonvpn.android.installreferrer.data.InstallReferrerData
import com.protonvpn.android.installreferrer.data.InstallReferrerStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GetInstallReferrerImpl @Inject constructor(
    private val mainScope: CoroutineScope,
    private val storage: InstallReferrerStorage,
    private val fetchInstallReferrer: FetchInstallReferrer,
) : GetInstallReferrer {

    private val mutex = Mutex()
    private var pendingFetch: Deferred<InstallReferrer?>? = null

    override suspend fun invoke(): InstallReferrer? {
        val fetch = mutex.withLock {
            storage.get().installReferrer?.let { return it }
            // The fetch runs in mainScope so that it completes and the result is stored even if callers stop
            // waiting for it. Concurrent callers share the same fetch.
            pendingFetch ?: mainScope.async { fetchAndStore() }.also { pendingFetch = it }
        }
        return fetch.await()
    }

    private suspend fun fetchAndStore(): InstallReferrer? =
        try {
            fetchInstallReferrer()?.also { storage.set(InstallReferrerData(installReferrer = it)) }
        } finally {
            mutex.withLock { pendingFetch = null }
        }
}
