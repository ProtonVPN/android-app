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

package com.protonvpn.app.appconfig

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.protonvpn.android.api.data.DebugApiPrefs
import com.protonvpn.android.appconfig.DefaultUserCountryTelephonyBased
import com.protonvpn.android.redesign.CountryId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DefaultUserCountryTelephonyBasedTests {

    private lateinit var appContext: Context
    private lateinit var telephonyManager: TelephonyManager
    private var now = 0L

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        telephonyManager = mockk()
        every { telephonyManager.phoneType } returns TelephonyManager.PHONE_TYPE_GSM
        every { telephonyManager.networkCountryIso } returns "ch"
    }

    private fun createUserCountry(debugApiPrefs: DebugApiPrefs? = null) =
        DefaultUserCountryTelephonyBased(appContext, telephonyManager, debugApiPrefs, ::now)

    @Test
    fun `country is read from telephony only once`() {
        val userCountry = createUserCountry()

        repeat(3) { assertEquals(CountryId("ch"), userCountry()) }

        verify(exactly = 1) { telephonyManager.networkCountryIso }
    }

    @Test
    fun `cached country expires after cache duration`() {
        val userCountry = createUserCountry()
        assertEquals(CountryId("ch"), userCountry())

        every { telephonyManager.networkCountryIso } returns "pl"
        now += DefaultUserCountryTelephonyBased.TELEPHONY_COUNTRY_CACHE_DURATION.inWholeMilliseconds - 1
        assertEquals(CountryId("ch"), userCountry())

        now += 1
        assertEquals(CountryId("pl"), userCountry())
    }

    @Test
    fun `network country change clears the cache`() {
        val userCountry = createUserCountry()
        assertEquals(CountryId("ch"), userCountry())

        every { telephonyManager.networkCountryIso } returns "pl"
        appContext.sendBroadcast(Intent(TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(CountryId("pl"), userCountry())
    }

    @Test
    fun `missing country is cached for a shorter time`() {
        every { telephonyManager.networkCountryIso } returns ""
        val userCountry = createUserCountry()

        repeat(3) { assertNull(userCountry()) }
        verify(exactly = 1) { telephonyManager.networkCountryIso }

        every { telephonyManager.networkCountryIso } returns "ch"
        now += DefaultUserCountryTelephonyBased.NO_TELEPHONY_COUNTRY_CACHE_DURATION.inWholeMilliseconds
        assertEquals(CountryId("ch"), userCountry())
    }

    @Test
    fun `debug country override takes precedence and doesn't read telephony`() {
        val debugApiPrefs = mockk<DebugApiPrefs> { every { country } returns "se" }
        val userCountry = createUserCountry(debugApiPrefs)

        assertEquals(CountryId("se"), userCountry())

        verify(exactly = 0) { telephonyManager.networkCountryIso }
    }
}
