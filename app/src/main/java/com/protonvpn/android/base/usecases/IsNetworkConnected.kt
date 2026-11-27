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

package com.protonvpn.android.base.usecases

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import me.proton.core.network.domain.NetworkManager
import me.proton.core.network.domain.NetworkStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the device has network connectivity.
 *
 * Unlike NetworkManager.isConnectedToNetwork() it doesn't query the system (two binder calls) on each
 * invocation: it returns the last status observed via NetworkManager.observe().
 *
 * The observed status lags behind the actual state: it's updated when the connectivity broadcast is processed on
 * the main thread. Right after a network change it may return the previous status, which is fine for deciding
 * whether to attempt API calls (they handle network errors). Where a stale value matters, e.g. when the process
 * may have been cached or frozen, use NetworkManager.isConnectedToNetwork() instead.
 */
interface IsNetworkConnected {
    operator fun invoke(): Boolean

    /** Emits the current value and then changes. */
    fun observe(): Flow<Boolean>
}

@Singleton
class IsNetworkConnectedImpl @Inject constructor(
    mainScope: CoroutineScope,
    private val networkManager: NetworkManager,
) : IsNetworkConnected {

    private val isConnected = MutableStateFlow<Boolean?>(null)

    init {
        networkManager.observe()
            .map { it != NetworkStatus.Disconnected }
            .onEach { isConnected.value = it }
            .launchIn(mainScope)
    }

    // Until the first status is observed query the system and keep the result, observed values replace it.
    override fun invoke(): Boolean =
        isConnected.value ?: networkManager.isConnectedToNetwork().also { isConnected.compareAndSet(null, it) }

    override fun observe(): Flow<Boolean> = isConnected.filterNotNull()
}
