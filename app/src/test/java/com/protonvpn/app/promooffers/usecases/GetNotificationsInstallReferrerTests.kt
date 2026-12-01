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

package com.protonvpn.app.promooffers.usecases

import com.protonvpn.android.installreferrer.InstallReferrer
import com.protonvpn.android.installreferrer.usecases.GetInstallReferrer
import com.protonvpn.android.promooffers.FakeIsNotificationsInstallReferrerFeatureFlagEnabled
import com.protonvpn.android.promooffers.usecases.GetNotificationsInstallReferrerImpl
import com.protonvpn.app.installreferrer.FakeGetInstallReferrer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

class GetNotificationsInstallReferrerTests {

    private lateinit var featureFlag: FakeIsNotificationsInstallReferrerFeatureFlagEnabled
    private lateinit var fakeGetInstallReferrer: FakeGetInstallReferrer
    private lateinit var getNotificationsInstallReferrer: GetNotificationsInstallReferrerImpl

    private val now = 1_000.days

    @Before
    fun setup() {
        featureFlag = FakeIsNotificationsInstallReferrerFeatureFlagEnabled(true)
        fakeGetInstallReferrer = FakeGetInstallReferrer(installReferrer(installedAgo = 1.days))
        getNotificationsInstallReferrer = createUseCase()
    }

    @Test
    fun `when installed recently then referrer is returned`() = runTest {
        assertEquals(REFERRER, getNotificationsInstallReferrer())
    }

    @Test
    fun `when feature flag is disabled then null is returned and referrer is not fetched`() = runTest {
        featureFlag.setEnabled(false)

        assertNull(getNotificationsInstallReferrer())
        assertEquals(0, fakeGetInstallReferrer.callCount)
    }

    @Test
    fun `when installed 90 days ago then null is returned`() = runTest {
        fakeGetInstallReferrer.installReferrer = installReferrer(installedAgo = 90.days)

        assertNull(getNotificationsInstallReferrer())
    }

    @Test
    fun `when installed just under 90 days ago then referrer is returned`() = runTest {
        fakeGetInstallReferrer.installReferrer = installReferrer(installedAgo = 90.days - 1.seconds)

        assertEquals(REFERRER, getNotificationsInstallReferrer())
    }

    @Test
    fun `when install time is unknown then null is returned`() = runTest {
        fakeGetInstallReferrer.installReferrer = InstallReferrer(REFERRER, installBeginTimestampSeconds = null)

        assertNull(getNotificationsInstallReferrer())
    }

    @Test
    fun `when referrer is blank then null is returned`() = runTest {
        fakeGetInstallReferrer.installReferrer = installReferrer(installedAgo = 1.days, referrer = "  ")

        assertNull(getNotificationsInstallReferrer())
    }

    @Test
    fun `when referrer is not available then null is returned`() = runTest {
        fakeGetInstallReferrer.installReferrer = null

        assertNull(getNotificationsInstallReferrer())
    }

    @Test
    fun `when fetching referrer times out then null is returned`() = runTest {
        val useCase = createUseCase(getInstallReferrer = object : GetInstallReferrer {
            override suspend fun invoke(): InstallReferrer? = awaitCancellation()
        })

        assertNull(useCase())
    }

    @Test
    fun `when fetching referrer throws then null is returned`() = runTest {
        val useCase = createUseCase(getInstallReferrer = object : GetInstallReferrer {
            override suspend fun invoke(): InstallReferrer? = throw IllegalStateException("test")
        })

        assertNull(useCase())
    }

    private fun createUseCase(
        getInstallReferrer: GetInstallReferrer = fakeGetInstallReferrer,
    ) = GetNotificationsInstallReferrerImpl(featureFlag, getInstallReferrer, { now.inWholeMilliseconds })

    private fun installReferrer(installedAgo: Duration, referrer: String = REFERRER) =
        InstallReferrer(referrer, installBeginTimestampSeconds = (now - installedAgo).inWholeSeconds)

    private companion object {
        const val REFERRER = "utm_source=google-play&utm_medium=organic"
    }
}
