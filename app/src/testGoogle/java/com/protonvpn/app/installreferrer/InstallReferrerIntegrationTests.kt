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

import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse
import com.protonvpn.android.api.ProtonApiRetroFit
import com.protonvpn.android.mmp.FakeIsMmpFeatureFlagEnabled
import com.protonvpn.android.mmp.events.data.MmpEventRequestBody
import com.protonvpn.android.mmp.events.data.MmpEventResponse
import com.protonvpn.android.mmp.events.MmpEventType
import com.protonvpn.android.mmp.events.usecases.SaveMmpEvent
import com.protonvpn.android.mmp.events.usecases.SendMmpEvents
import com.protonvpn.android.promooffers.FakeIsNotificationsInstallReferrerFeatureFlagEnabled
import com.protonvpn.android.promooffers.data.ApiNotificationManager
import com.protonvpn.android.promooffers.data.ApiNotificationsResponse
import com.protonvpn.app.installreferrer.FakeInstallReferrerClient.Behavior
import com.protonvpn.app.mmp.events.TestMmpEvent
import com.protonvpn.app.mmp.events.data.TestMmpEventResponse
import com.protonvpn.app.testRules.RobolectricHiltAndroidRule
import com.protonvpn.mocks.TestProtonApiRetroFitWrapper
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import me.proton.core.network.domain.ApiResult
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.inject.Inject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Tests the install referrer flow from its users (notifications request, MMP events) down to the Google Play
 * install referrer client. Only Google Play, the backend API and the feature flags are faked.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class InstallReferrerIntegrationTests {

    @get:Rule
    val hiltRule = RobolectricHiltAndroidRule(this)

    @Inject lateinit var apiNotificationManager: ApiNotificationManager
    @Inject lateinit var sendMmpEvents: SendMmpEvents
    @Inject lateinit var saveMmpEvent: SaveMmpEvent
    @Inject lateinit var testScope: TestScope
    @Inject lateinit var testApiWrapper: TestProtonApiRetroFitWrapper
    @Inject lateinit var playClient: FakeInstallReferrerClient
    @Inject lateinit var notificationsReferrerFlag: FakeIsNotificationsInstallReferrerFeatureFlagEnabled
    @Inject lateinit var mmpFlag: FakeIsMmpFeatureFlagEnabled

    private lateinit var api: ApiOverrides

    @Before
    fun setup() {
        hiltRule.inject()
        api = ApiOverrides(testApiWrapper.api)
        testApiWrapper.api = api
        // Install times need to be in the past.
        testScope.advanceTimeBy(1000.days)
        notificationsReferrerFlag.setEnabled(true)
        mmpFlag.setEnabled(false)
    }

    @Test
    fun `notifications request includes the referrer of a recent install`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 1.days)

        assertEquals(REFERRER, updateNotifications())
    }

    @Test
    fun `notifications request includes the referrer until 90 days after install`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 90.days - 1.seconds)

        assertEquals(REFERRER, updateNotifications())
    }

    @Test
    fun `notifications request doesn't include the referrer 90 days after install`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 90.days)

        assertNull(updateNotifications())
    }

    @Test
    fun `notifications request stops including the referrer once 90 days pass`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 89.days)
        assertEquals(REFERRER, updateNotifications())

        testScope.advanceTimeBy(1.days)

        assertNull(updateNotifications())
    }

    @Test
    fun `notifications request doesn't include the referrer when install time is unknown`() = testScope.runTest {
        playClient.behavior = Behavior.Ok(REFERRER, installBeginTimestampSeconds = 0)

        assertNull(updateNotifications())
    }

    @Test
    fun `notifications request doesn't include a blank referrer`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 1.days, referrer = " ")

        assertNull(updateNotifications())
    }

    @Test
    fun `when feature flag is disabled then referrer is not sent and Play is not contacted`() = testScope.runTest {
        notificationsReferrerFlag.setEnabled(false)
        playClient.behavior = playOk(installedAgo = 1.days)

        assertNull(updateNotifications())
        assertEquals(0, playClient.startConnectionCount)
    }

    @Test
    fun `referrer is fetched from Play only once`() = testScope.runTest {
        playClient.behavior = playOk(installedAgo = 1.days)

        assertEquals(REFERRER, updateNotifications())
        assertEquals(REFERRER, updateNotifications())
        assertEquals(1, playClient.startConnectionCount)
    }

    @Test
    fun `when Play setup fails then notifications are fetched without referrer and it is retried later`() =
        testFailureIsRetried(Behavior.SetupFailed(InstallReferrerResponse.SERVICE_UNAVAILABLE))

    @Test
    fun `when Play disconnects then notifications are fetched without referrer and it is retried later`() =
        testFailureIsRetried(Behavior.Disconnected)

    @Test
    fun `when connecting to Play throws then notifications are fetched without referrer and it is retried later`() =
        testFailureIsRetried(Behavior.ConnectThrows)

    @Test
    fun `when reading referrer throws then notifications are fetched without referrer and it is retried later`() =
        testFailureIsRetried(Behavior.ReadThrows)

    @Test
    fun `when Play returns null referrer then notifications are fetched without referrer and it is retried later`() =
        testFailureIsRetried(playOk(installedAgo = 1.days, referrer = null))

    @Test
    fun `when Play responds late then notifications are fetched without referrer until it responds`() =
        testScope.runTest {
            playClient.behavior = Behavior.NoResponse

            assertNull(updateNotifications())
            assertNull(updateNotifications())
            assertEquals(1, playClient.startConnectionCount)

            playClient.respond(playOk(installedAgo = 1.days))

            assertEquals(REFERRER, updateNotifications())
            assertEquals(1, playClient.startConnectionCount)
            assertEquals(1, playClient.endConnectionCount)
        }

    @Test
    fun `when Play disconnects after responding then referrer is sent`() = testScope.runTest {
        playClient.behavior = Behavior.OkThenDisconnected(playOk(installedAgo = 1.days))

        assertEquals(REFERRER, updateNotifications())
    }

    @Test
    fun `MMP events include the referrer`() = testScope.runTest {
        mmpFlag.setEnabled(true)
        playClient.behavior = playOk(installedAgo = 1.days)

        val events = sendMmpEvent()

        assertEquals(REFERRER, events?.single()?.installRef)
        assertTrue(events?.single()?.asid?.isNotEmpty() == true)
    }

    @Test
    fun `MMP events keep the same asid`() = testScope.runTest {
        mmpFlag.setEnabled(true)
        playClient.behavior = playOk(installedAgo = 1.days)

        val firstAsid = sendMmpEvent()?.single()?.asid
        val secondAsid = sendMmpEvent()?.single()?.asid

        assertTrue(firstAsid?.isNotEmpty() == true)
        assertEquals(firstAsid, secondAsid)
    }

    @Test
    fun `when MMP is disabled then events are not sent and Play is not contacted`() = testScope.runTest {
        notificationsReferrerFlag.setEnabled(false)
        mmpFlag.setEnabled(false)
        playClient.behavior = playOk(installedAgo = 1.days)

        assertNull(sendMmpEvent())
        assertEquals(0, playClient.startConnectionCount)
    }

    @Test
    fun `when MMP is disabled then saving MMP events doesn't contact Play`() = testScope.runTest {
        notificationsReferrerFlag.setEnabled(false)
        mmpFlag.setEnabled(false)
        playClient.behavior = playOk(installedAgo = 1.days)

        saveMmpEvent(MmpEventType.Open)

        assertEquals(0, playClient.startConnectionCount)
    }

    @Test
    fun `when Play fails then MMP events are sent once the referrer is available`() = testScope.runTest {
        mmpFlag.setEnabled(true)
        playClient.behavior = Behavior.Disconnected

        assertNull(sendMmpEvent())

        playClient.behavior = playOk(installedAgo = 1.days)
        assertEquals(REFERRER, sendMmpEvent()?.single()?.installRef)
    }

    @Test
    fun `MMP and notifications requesting the referrer at the same time contact Play once`() =
        testScope.runTest {
            mmpFlag.setEnabled(true)
            playClient.behavior = Behavior.NoResponse

            var notificationsReferrer: String? = null
            var mmpEvents: List<MmpEventRequestBody>? = null
            val notificationsJob = launch { notificationsReferrer = updateNotifications() }
            val mmpJob = launch { mmpEvents = sendMmpEvent() }
            playClient.respond(playOk(installedAgo = 1.days))
            notificationsJob.join()
            mmpJob.join()

            assertEquals(1, playClient.startConnectionCount)
            assertEquals(REFERRER, notificationsReferrer)
            assertEquals(REFERRER, mmpEvents?.single()?.installRef)
        }

    @Test
    fun `referrer fetched for MMP is reused by notifications`() = testScope.runTest {
        notificationsReferrerFlag.setEnabled(false)
        mmpFlag.setEnabled(true)
        playClient.behavior = playOk(installedAgo = 1.days)
        sendMmpEvent()

        notificationsReferrerFlag.setEnabled(true)

        assertEquals(REFERRER, updateNotifications())
        assertEquals(1, playClient.startConnectionCount)
    }

    private fun testFailureIsRetried(failure: Behavior) = testScope.runTest {
        playClient.behavior = failure

        assertNull(updateNotifications())

        playClient.behavior = playOk(installedAgo = 1.days)
        assertEquals(REFERRER, updateNotifications())
    }

    /** Fetches notifications and returns the install referrer sent with the request. */
    private suspend fun updateNotifications(): String? {
        val result = apiNotificationManager.updateNotifications()
        assertTrue(result is ApiResult.Success, "Notifications request failed: $result")
        return api.notificationsReferrers.last()
    }

    /** Sends an MMP event and returns the request body or null if nothing was sent. */
    private suspend fun sendMmpEvent(): List<MmpEventRequestBody>? {
        val requestCount = api.mmpRequests.size
        sendMmpEvents(listOf(TestMmpEvent.create()))
        return api.mmpRequests.drop(requestCount).singleOrNull()
    }

    private fun playOk(installedAgo: Duration, referrer: String? = REFERRER) =
        Behavior.Ok(referrer, (testScope.currentTime.milliseconds - installedAgo).inWholeSeconds)

    private class ApiOverrides(realApi: ProtonApiRetroFit) : ProtonApiRetroFit by realApi {
        val notificationsReferrers = mutableListOf<String?>()
        val mmpRequests = mutableListOf<List<MmpEventRequestBody>>()

        override suspend fun getApiNotifications(
            supportedFormats: List<String>,
            fullScreenImageWidthPx: Int,
            fullScreenImageHeightPx: Int,
            installReferrer: String?,
            netzone: String?,
        ): ApiResult<ApiNotificationsResponse> {
            notificationsReferrers += installReferrer
            return ApiResult.Success(ApiNotificationsResponse(emptyList()))
        }

        override suspend fun postMmpEvents(body: List<MmpEventRequestBody>): ApiResult<MmpEventResponse> {
            mmpRequests += body
            return TestMmpEventResponse.Success.create()
        }
    }

    private companion object {
        const val REFERRER = "utm_source=google-play&utm_medium=cpc&utm_campaign=test"
    }
}
