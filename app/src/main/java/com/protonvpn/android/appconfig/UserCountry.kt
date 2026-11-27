/*
 * Copyright (c) 2024. Proton AG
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

package com.protonvpn.android.appconfig

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telephony.TelephonyManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.protonvpn.android.api.data.DebugApiPrefs
import com.protonvpn.android.di.ElapsedRealtimeClock
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.ui.home.ServerListUpdaterPrefs
import com.protonvpn.android.utils.mobileCountryCode
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

interface UserCountryTelephonyBased {
    operator fun invoke(): CountryId?
}

/**
 * Reading the country from TelephonyManager takes several binder calls and it's used on every API request that
 * includes the country header, so cache it. The cache is cleared when the network country changes (API 29+) and
 * expires after TELEPHONY_COUNTRY_CACHE_DURATION as a fallback (e.g. on older Android versions).
 * A missing country (e.g. not yet registered with a cellular network) expires sooner.
 */
@Singleton
class DefaultUserCountryTelephonyBased @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val telephonyManager: TelephonyManager?,
    private val debugApiPrefs: DebugApiPrefs?,
    @param:ElapsedRealtimeClock private val clock: () -> Long,
) : UserCountryTelephonyBased {

    private data class CachedCountry(val countryCode: String?, val timestampMs: Long)

    private val lock = Any()
    private var cachedCountry: CachedCountry? = null
    private var isChangeReceiverRegistered = false

    override fun invoke(): CountryId? = (debugApiPrefs?.country ?: cachedMobileCountryCode())
        ?.let { CountryId(it) }

    private fun cachedMobileCountryCode(): String? {
        if (telephonyManager == null) return null
        synchronized(lock) {
            registerChangeReceiverOnce()
            val now = clock()
            val cached = cachedCountry
            if (cached != null && now - cached.timestampMs < cacheDurationMs(cached.countryCode)) {
                return cached.countryCode
            }
            return telephonyManager.mobileCountryCode().also { cachedCountry = CachedCountry(it, now) }
        }
    }

    private fun cacheDurationMs(countryCode: String?) =
        (if (countryCode != null) TELEPHONY_COUNTRY_CACHE_DURATION else NO_TELEPHONY_COUNTRY_CACHE_DURATION)
            .inWholeMilliseconds

    private fun registerChangeReceiverOnce() {
        if (isChangeReceiverRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        isChangeReceiverRegistered = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                ProtonLogger.logCustom(LogCategory.APP, "Network country changed, clearing cached telephony country")
                synchronized(lock) { cachedCountry = null }
            }
        }
        // The broadcast is sent by the phone process (radio uid), not by the system server, so the receiver
        // must be registered as exported. It's a protected broadcast so only the system can send it.
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    companion object {
        @VisibleForTesting
        val TELEPHONY_COUNTRY_CACHE_DURATION = 10.minutes

        @VisibleForTesting
        val NO_TELEPHONY_COUNTRY_CACHE_DURATION = 1.minutes
    }
}

@Reusable
class UserCountryIpBased @Inject constructor(
    private val prefs: ServerListUpdaterPrefs,
    private val debugApiPrefs: DebugApiPrefs?,
) {
    operator fun invoke(): CountryId? = (debugApiPrefs?.country ?: prefs.lastKnownCountry)
        ?.let { CountryId(it) }

    @Suppress("IfThenToElvis")
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<CountryId?> =
        if (debugApiPrefs != null) {
            debugApiPrefs.countryFlow.flatMapLatest { debugOverrideCountry ->
                if (debugOverrideCountry != null) flowOf(debugOverrideCountry)
                else prefs.lastKnownCountryFlow
            }
        } else {
            prefs.lastKnownCountryFlow
        }.map { CountryId(it) }
}

@Reusable
class UserCountryTimezoneBased @Inject constructor(
    private val debugApiPrefs: DebugApiPrefs?,
) {
    operator fun invoke(): CountryId? =
        (debugApiPrefs?.country ?: timezoneToCountry[TimeZone.getDefault().id])
            ?.let { CountryId(it) }

    companion object {

        // Timezones that uniquely identify a single country.
        // Only includes cases where the timezone ID maps unambiguously to one country.
        private val timezoneToCountry: Map<String, String> = mapOf(
            "Asia/Tehran" to "IR",       // Iran          (+03:30)
            "Asia/Yangon" to "MM",       // Myanmar       (+06:30)
            "Asia/Rangoon" to "MM",      // Myanmar - legacy ID
        )
    }
}

@Reusable
class UserCountryPhysical @Inject constructor(
    private val telephony: UserCountryTelephonyBased,
    private val timezone: UserCountryTimezoneBased,
    private val ip: UserCountryIpBased,
) {
    operator fun invoke(): CountryId? = telephony() ?: timezone() ?: ip()
}
