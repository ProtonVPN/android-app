/*
 * Copyright (c) 2023. Proton AG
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

package com.protonvpn.test.shared

import me.proton.core.network.domain.NetworkManager
import me.proton.core.network.domain.NetworkStatus

class MockNetworkManager(
    initialStatus: NetworkStatus = NetworkStatus.Unmetered
) : NetworkManager() {

    var currentStatus: NetworkStatus = initialStatus
        private set

    var networkStatusReads = 0
        private set

    override val networkStatus: NetworkStatus get() {
        networkStatusReads++
        return currentStatus
    }
    override fun register() {}
    override fun unregister() {}

    /** Sets the status and notifies this instance's observers, like a connectivity broadcast would. */
    fun setStatusAndNotify(status: NetworkStatus) {
        currentStatus = status
        notifyObservers(status)
    }
}
