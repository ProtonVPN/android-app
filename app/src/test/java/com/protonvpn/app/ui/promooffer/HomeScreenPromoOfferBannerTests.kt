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

package com.protonvpn.app.ui.promooffer

import app.cash.turbine.test
import com.protonvpn.android.promooffers.data.ApiNotification
import com.protonvpn.android.promooffers.data.ApiNotificationManager
import com.protonvpn.android.promooffers.data.ApiNotificationOfferButton
import com.protonvpn.android.promooffers.data.ApiNotificationProductDetails
import com.protonvpn.android.promooffers.data.ApiNotificationProductDetailsGoogle
import com.protonvpn.android.promooffers.data.ApiNotificationTypes
import com.protonvpn.android.promooffers.data.PromoOffersPrefs
import com.protonvpn.android.promooffers.ui.HomeScreenPromoBannerFlow
import com.protonvpn.android.promooffers.ui.NotificationIapParams
import com.protonvpn.android.promooffers.ui.PromoOfferBannerState
import com.protonvpn.android.promooffers.usecase.EnsureIapOfferStillValid
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.test.shared.ApiNotificationTestHelper.mockFullScreenImagePanel
import com.protonvpn.test.shared.ApiNotificationTestHelper.mockOffer
import com.protonvpn.test.shared.MockSharedPreferencesProvider
import com.protonvpn.test.shared.TestIapConstants
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.every
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeScreenPromoOfferBannerTests {

    @MockK
    private lateinit var mockEnsureIapOfferStillValid: EnsureIapOfferStillValid

    @MockK
    private lateinit var mockNotificationManager: ApiNotificationManager

    private lateinit var activeNotifications: MutableStateFlow<List<ApiNotification>>
    private lateinit var promoOffersPrefs: PromoOffersPrefs

    private lateinit var homeScreenBannerFlow: HomeScreenPromoBannerFlow

    @Before
    fun setup() {
        MockKAnnotations.init(this)

        activeNotifications = MutableStateFlow(emptyList())
        every { mockNotificationManager.activeListFlow } returns activeNotifications
        coEvery { mockEnsureIapOfferStillValid.invoke(any<NotificationIapParams>()) } returns true

        promoOffersPrefs = PromoOffersPrefs(MockSharedPreferencesProvider())
        homeScreenBannerFlow =
            HomeScreenPromoBannerFlow(mockNotificationManager, promoOffersPrefs, mockEnsureIapOfferStillValid)
    }

    @Test
    fun `when a banner notification is active it is emitted`() = runTest {
        val action = ApiNotificationOfferButton(url = "action url")
        val banner = mockFullScreenImagePanel(
            darkModeImageUrl = "dark url",
            lightThemeImageUrl = "light url",
            "alternative text",
            button = action
        )
        val offer = mockOffer("id", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = banner)
        activeNotifications.value = listOf(offer)

        val uiBannerDark = homeScreenBannerFlow(isNighMode = true).first()
        val uiBannerLight = homeScreenBannerFlow(isNighMode = false).first()
        val expectedDark = PromoOfferBannerState(
            "dark url", "alternative text", action, isDismissible = false, endTimestamp = null, notificationId = "id", reference = null
        )
        val expectedLight = expectedDark.copy(imageUrl = "light url")

        assertEquals(expectedDark, uiBannerDark)
        assertEquals(expectedLight, uiBannerLight)
    }

    @Test
    fun `banner notifications with missing image or action are ignored`() = runTest {
        val actionNoUrl = ApiNotificationOfferButton(url = "")
        val bannerNoActionUrl =
            mockFullScreenImagePanel("image url", "image url", "alternative text", button = actionNoUrl)
        val offerNoActionUrl =
            mockOffer("id2", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = bannerNoActionUrl)
        val offerNoPanel = mockOffer("id3", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER)

        activeNotifications.value = listOf(offerNoPanel, offerNoActionUrl)
        assertNull(homeScreenBannerFlow(isNighMode = true).first())
    }

    @Test
    fun `notification with unknown action type are ignored`() = runTest {
        val unsupportedAction = ApiNotificationOfferButton(action = "unsupported")
        val banner =
            mockFullScreenImagePanel("image url", "image url", "alternative text", button = unsupportedAction)
        val offer = mockOffer("id", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = banner)
        activeNotifications.value = listOf(offer)
        assertNull(homeScreenBannerFlow(isNighMode = false).first())
    }

    @Test
    fun `notifications of other types are ignored`() = runTest {
        val action = ApiNotificationOfferButton(url = "action url")
        val banner = mockFullScreenImagePanel("image url", "image url", "alternative text", button = action)
        val popupOffer = mockOffer("id", type = ApiNotificationTypes.TYPE_ONE_TIME_POPUP, panel = banner)

        activeNotifications.value = listOf(popupOffer)
        assertNull(homeScreenBannerFlow(isNighMode = true).first())
    }

    @Test
    fun `dismissing an offer hides it`() = runTest {
        val action = ApiNotificationOfferButton(url = "action url")
        val banner = mockFullScreenImagePanel("image url", "image_url", "alternative text", button = action)
        val offer = mockOffer("id", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = banner)
        activeNotifications.value = listOf(offer)

        val uiBanner = PromoOfferBannerState(
            "image url", "alternative text", action, isDismissible = false, endTimestamp = null, notificationId = "id", reference = null
        )
        homeScreenBannerFlow(isNighMode = true).test {
            assertEquals(uiBanner, awaitItem())

            // Dismiss the banner.
            promoOffersPrefs.addVisitedOffer("id")
            assertEquals(null, awaitItem())
        }
    }

    @Test
    fun `dismissing a new offer hides it even when the visited offers cache is full`() = runTest {
        val action = ApiNotificationOfferButton(url = "action url")
        val banner = mockFullScreenImagePanel("image url", "image_url", "alternative text", button = action)
        val offer = mockOffer("new-id", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = banner)
        activeNotifications.value = listOf(offer)

        // Fill the visited offers cache well beyond any reasonable limit before the new offer is dismissed.
        repeat(1000) { promoOffersPrefs.addVisitedOffer("filler-offer-$it") }

        val uiBanner = PromoOfferBannerState(
            "image url", "alternative text", action, isDismissible = false, endTimestamp = null, notificationId = "new-id", reference = null
        )
        homeScreenBannerFlow(isNighMode = true).test {
            assertEquals(uiBanner, awaitItem())
            promoOffersPrefs.addVisitedOffer("new-id")
            assertEquals(null, awaitItem())
        }
    }

    @Test
    fun `notification with IAP is displayed only when eligible`() = runTest {
        val productDetails = ApiNotificationProductDetailsGoogle(PaymentCycle.Month(1), offerTag = TestIapConstants.INTRO_PRICE_TAG)
        val action = ApiNotificationOfferButton(
            action = "IapPopup",
            panel = mockFullScreenImagePanel(
                lightThemeImageUrl = "image url",
                darkModeImageUrl = "image url",
                iapProductDetails = ApiNotificationProductDetails(google = productDetails)
            )
        )
        val banner = mockFullScreenImagePanel("image url", "image url", "alternative text", button = action)
        val offer = mockOffer("id", type = ApiNotificationTypes.TYPE_HOME_SCREEN_BANNER, panel = banner)
        activeNotifications.value = listOf(offer)

        val uiBanner = PromoOfferBannerState(
            "image url", "alternative text", action, isDismissible = false, endTimestamp = null, notificationId = "id", reference = null
        )

        homeScreenBannerFlow(isNighMode = true).test {
            assertEquals(uiBanner, awaitItem())
        }
        coEvery { mockEnsureIapOfferStillValid.invoke(any<NotificationIapParams>()) } returns false
        homeScreenBannerFlow(isNighMode = true).test {
            assertEquals(null, awaitItem())
        }
    }
}
