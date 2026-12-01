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

package com.protonvpn.android.promooffers.usecases

import com.protonvpn.android.di.WallClock
import com.protonvpn.android.installreferrer.usecases.GetInstallReferrer
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.promooffers.IsNotificationsInstallReferrerFeatureFlagEnabled
import dagger.Reusable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Returns the install referrer to be sent with the notifications request. It is only sent during the first
 * 90 days after installation.
 */
interface GetNotificationsInstallReferrer {
    suspend operator fun invoke(): String?
}

@Reusable
class GetNotificationsInstallReferrerImpl @Inject constructor(
    private val isFeatureFlagEnabled: IsNotificationsInstallReferrerFeatureFlagEnabled,
    private val getInstallReferrer: GetInstallReferrer,
    @param:WallClock private val wallClockMs: () -> Long,
) : GetNotificationsInstallReferrer {

    override suspend fun invoke(): String? {
        if (!isFeatureFlagEnabled()) return null

        val installReferrer = try {
            withTimeoutOrNull(FETCH_TIMEOUT) { getInstallReferrer() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProtonLogger.logCustom(LogCategory.APP, "Failed to get install referrer: ${e.message}")
            null
        } ?: return null

        // Play doesn't know the install time e.g. for sideloaded apps, don't send the referrer then.
        val installTimeMs = installReferrer.installBeginTimestampSeconds?.seconds?.inWholeMilliseconds
            ?: return null
        val isWithinMaxAge = wallClockMs() - installTimeMs < MAX_INSTALL_AGE.inWholeMilliseconds
        return installReferrer.referrer.takeIf { isWithinMaxAge && it.isNotBlank() }
    }

    private companion object {
        val MAX_INSTALL_AGE = 90.days
        val FETCH_TIMEOUT = 2.seconds
    }
}
