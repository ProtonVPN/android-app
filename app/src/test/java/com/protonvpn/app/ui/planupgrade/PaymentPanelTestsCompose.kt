/*
 * Copyright (c) 2026. Proton AG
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

package com.protonvpn.app.ui.planupgrade

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToLog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.di.Distinct
import com.protonvpn.android.di.WallClock
import com.protonvpn.android.mmp.events.usecases.SaveMmpEvent
import com.protonvpn.android.telemetry.UpgradeTelemetry
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.android.ui.planupgrade.PaymentPanel
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.usecase.GetUpgradeDialogPlansConfig
import com.protonvpn.android.ui.planupgrade.usecase.LoadPlansConfig
import com.protonvpn.android.ui.planupgrade.usecase.LoadSubscriptionPlans
import com.protonvpn.android.ui.planupgrade.usecase.UpgradeDialogLoadPlansConfig
import com.protonvpn.android.utils.Constants
import com.protonvpn.android.utils.UserPlanManager
import com.protonvpn.app.testRules.RobolectricHiltAndroidRule
import com.protonvpn.test.shared.TestIapConstants
import com.protonvpn.test.shared.createOffer
import com.protonvpn.test.shared.createOffersWithDiscount
import com.protonvpn.test.shared.createProduct
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import me.proton.android.payment.di.ScreenUseCaseModule
import me.proton.android.payment.product.fake.FakeGetProducts
import me.proton.android.payment.product.model.Product
import me.proton.android.payment.product.usecase.GetProducts
import me.proton.android.payment.purchase.fake.FakeObserveSessionState
import me.proton.android.payment.purchase.fake.FakePurchaseProduct
import me.proton.android.payment.purchase.model.SessionState
import me.proton.android.payment.purchase.usecase.ObserveSessionState
import me.proton.android.payment.purchase.usecase.PurchaseProduct
import me.proton.android.payment.subscription.fake.FakeGetSubscriptions
import me.proton.android.payment.subscription.usecase.GetSubscriptions
import me.proton.test.fusion.Fusion.node
import me.proton.test.fusion.ui.compose.FusionComposeTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@UninstallModules(ScreenUseCaseModule::class)
@RunWith(RobolectricTestRunner::class)
@HiltAndroidTest
class PaymentPanelTestsCompose : FusionComposeTest() {

    @Module
    @InstallIn(SingletonComponent::class)
    class FakePaymentsModule {
        @Provides
        @Singleton
        fun fakeGetProducts() = FakeGetProducts()

        @Provides
        fun getProducts(fake: FakeGetProducts): GetProducts = fake

        @Provides
        fun observeSessionState(): ObserveSessionState = FakeObserveSessionState().apply {
            // FakeObserveSessionState uses SharedFlow instead of StateFlow and starts with no state.
            this.emit(SessionState.Idle)
        }

        @Provides
        fun purchaseProduct(): PurchaseProduct = FakePurchaseProduct()

        @Provides
        fun getSubscriptions(): GetSubscriptions = FakeGetSubscriptions()

        // Note: ideally we would inject a GetPaymentAvailability that is fixed to enabled.
    }

    @Inject lateinit var testGetProducts: FakeGetProducts
    @Inject lateinit var viewModelInjector: UpgradeDialogViewModelInjector

    @get:Rule
    val hiltRule = RobolectricHiltAndroidRule(this)

    @Before
    fun setup() {
        hiltRule.inject()
        ShadowLog.stream = System.out // Redirect Logcat to console
    }

    @Test
    fun renewTextBasePlanOnly() = runTest {
        val baseOffer = createOffer(PaymentCycle.Month(1), listOf(199))
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", listOf(baseOffer))),
            LoadPlansConfig.WithOptionalDiscount(listOf("vpn2022"), listOf(PaymentCycle.Month(1)), listOf("unknownTag"))
        )
        node.withTag("renewInfoText")
            .assertContainsText("Subscription auto renews at €1.99/month")
    }

    @Test
    fun renewTextOfferSingleCycle() = runTest {
        val discountOffers = createOffersWithDiscount(PaymentCycle.Week(1), 99, 199, "USD")
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022",discountOffers)),
            LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null)
        )
        node.withTag("renewInfoText")
            .assertContainsText("Special offer. Auto renews at $1.99/week")
    }

    @Test
    fun renewTextOfferMultiCycle() = runTest {
        val discount2yOffers = createOffersWithDiscount(
            paymentCycle = PaymentCycle.Year(1),
            discountPriceCents = 4999,
            basePriceCents = 9999,
            currency = "PLN",
            offerCycleCount = 2,
        )
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", discount2yOffers)),
            LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null)
        )
        node.withTag("renewInfoText")
            .assertContainsText("PLN 49.99/year for the first 2 years, then auto renews at PLN 99.99/year")
    }

    @Test
    fun renewTextOffer2MonthCycle() = runTest {
        val discount = createOffersWithDiscount(
            PaymentCycle.Month(2),
            discountPriceCents = 199,
            basePriceCents = 599,
            currency = "USD",
        )
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", discount)),
            LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null)
        )
        node.withTag("renewInfoText")
            .assertContainsText("Special offer. Auto renews at $5.99 every 2 months")
    }

    @Test
    fun renewTextOfferMultiCycle2MonthCycle() = runTest {
        val discount = createOffersWithDiscount(
            PaymentCycle.Month(2),
            discountPriceCents = 199,
            basePriceCents = 599,
            currency = "USD",
            offerCycleCount = 2,
        )
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", discount)),
            LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null)
        )
        node.withTag("renewInfoText")
            .assertContainsText("$1.99 every 2 months for the first 4 months, then auto renews at $5.99 every 2 months")
    }

    @Test
    fun `when selected cycle has discount price then button says claim offer`() = runTest {
        val discountOffers = createOffersWithDiscount(PaymentCycle.Year(1), 4999, 9999, "USD")
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", discountOffers)),
            LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null)
        )
        composeRule.onNodeWithText("Claim offer").assertExists()
    }

    @Test
    fun `when selected cycle has base price then button says get plan`() = runTest {
        val baseOffer = createOffer(PaymentCycle.Month(1), listOf(199))
        setupComposablesAndLoadPlans(
            listOf(createProduct("id", "vpn2022", listOf(baseOffer))),
            LoadPlansConfig.WithOptionalDiscount(listOf("vpn2022"), listOf(PaymentCycle.Month(1)), listOf("unknownTag"))
        )
        composeRule.onNodeWithText("Claim offer").assertDoesNotExist()
        composeRule.onNodeWithText("Get ", substring = true).assertExists()
    }

    @Test
    fun `when Unlimited is tapped in plan switcher then it is selected`() = runTest {
        val config = LoadPlansConfig.WithOptionalDiscount(
            listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN),
            listOf(PaymentCycle.Month(1)),
            emptyList()
        )
        setupComposablesAndLoadPlans(
            listOf(
                createProduct("plus", Constants.CURRENT_PLUS_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(999)))),
                createProduct("unlimited", Constants.CURRENT_BUNDLE_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(1999)))),
            ),
            config
        )
        composeRule.onNodeWithText(Constants.CURRENT_PLUS_PLAN_LABEL).assertIsSelected()
        composeRule.onNodeWithText(Constants.CURRENT_BUNDLE_PLAN_SHORT_LABEL).assertIsNotSelected().performClick()
        composeRule.onNodeWithText(Constants.CURRENT_BUNDLE_PLAN_SHORT_LABEL).assertIsSelected()
        node.withTag("cycleP1M").assertContainsText("€19.99")
    }

    @Test
    fun cyclePerMonthPrice() = runTest {
        val tags = listOf("tag")
        val offers = listOf(
            createOffer(PaymentCycle.Week(1), listOf(100), tags = tags),
            createOffer(PaymentCycle.Month(1), listOf(200), tags = tags),
            createOffer(PaymentCycle.Month(2), listOf(300), tags = tags),
            createOffer(PaymentCycle.Year(1), listOf(600), tags = tags),
        )
        // All products must be on the same plan.
        val products = offers.map { offer -> createProduct("id", "plan", listOf(offer)) }
        setupComposablesAndLoadPlans(products, LoadPlansConfig.WithOfferTag(tags.first(), tags.first()), null)

        assertPriceString("cycleP1W", "€1.00", null)
        assertPriceString("cycleP1M", "€2.00", null)
        assertPriceString("cycleP2M", "€3.00", "€1.50 /month")
        assertPriceString("cycleP1Y", "€6.00", "€0.50 /month")
    }

    @Test
    fun cycleNoPerMonthPriceOnMultiCycleMonthlyOffer() = runTest {
        val offers = createOffersWithDiscount(PaymentCycle.Month(1), 99, 199, offerCycleCount = 2)
        val products = listOf(createProduct("id", "plan", offers))
        setupComposablesAndLoadPlans(products, LoadPlansConfig.WithOfferTag(TestIapConstants.INTRO_PRICE_TAG, null))

        assertPriceString("cycleP1M", "€0.99", null)
    }

    private suspend fun setupComposablesAndLoadPlans(
        products: List<Product>,
        loadPlansConfig: LoadPlansConfig,
        preselectedCycle: PaymentCycle? = null
    ) {
        testGetProducts.setProductsToReturn(products)
        val viewModel = viewModelInjector.createViewModel()
        val config = UpgradeDialogLoadPlansConfig(
            planSelection = loadPlansConfig,
            preselectedCycle = preselectedCycle,
            showDiscountBadge = false,
            notificationReference = null,
        )
        viewModel.loadPlansForTests(config)
        composeRule.setContent {
            val state = viewModel.fullPanelState.collectAsStateWithLifecycle().value
            PaymentPanel(state, {})
        }
        composeRule.onRoot().printToLog("Compose")
    }

    private fun assertPriceString(
        cycleTag: String,
        expectedPrice: String,
        expectedPerMonthPrice: String?,
    ) {
        // Use ComposeTestRule directly, Fusion doesn't offer assert for equal text 🙄
        val pricesNodes = composeRule.onNodeWithTag(cycleTag, useUnmergedTree = true)
            .onChildren()
            .filterToOne(hasTestTag("prices"))
            .onChildren()
        pricesNodes.onFirst().assertTextEquals(expectedPrice)
        if (expectedPerMonthPrice != null) {
            pricesNodes.onLast().assertTextEquals(expectedPerMonthPrice)
        } else {
            pricesNodes.assertCountEquals(1)
        }
    }
}

@Distinct
class UpgradeDialogViewModelInjector @Inject constructor(
    private val currentUser: CurrentUser,
    private val upgradeTelemetry: UpgradeTelemetry,
    private val getUpgradeDialogPlansConfig: GetUpgradeDialogPlansConfig,
    private val loadSubscriptionPlans: LoadSubscriptionPlans,
    private val purchaseProduct: PurchaseProduct,
    private val observeSessionState: ObserveSessionState,
    private val userPlanManager: UserPlanManager,
    private val saveMmpEvent: SaveMmpEvent,
    @param:WallClock private val clock: () -> Long,
) {
    fun createViewModel() = UpgradeDialogViewModel(
        currentUser = currentUser,
        upgradeTelemetry = upgradeTelemetry,
        getUpgradeDialogPlansConfig = getUpgradeDialogPlansConfig,
        loadSubscriptionPlans = loadSubscriptionPlans::invoke,
        purchaseProduct = purchaseProduct,
        observePaymentSessionState = observeSessionState,
        userPlanManager = userPlanManager,
        saveMmpEvent = saveMmpEvent,
        clock = clock,
        appMovedToBackground = emptyFlow(),
    )
}
