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

package com.protonvpn.app.ui.planupgrade

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.protonvpn.android.R
import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.mmp.events.MmpEvent
import com.protonvpn.android.mmp.events.MmpEventType
import com.protonvpn.android.mmp.events.usecases.SaveMmpEvent
import com.protonvpn.android.promooffers.data.ApiNotification
import com.protonvpn.android.promooffers.data.ApiNotificationOfferPanel
import com.protonvpn.android.promooffers.data.ApiNotificationProductDetails
import com.protonvpn.android.promooffers.data.ApiNotificationProductDetailsGoogle
import com.protonvpn.android.promooffers.data.ApiNotificationTypes
import com.protonvpn.android.promooffers.ui.NotificationIapParams
import com.protonvpn.android.settings.data.EffectiveCurrentUserSettings
import com.protonvpn.android.settings.data.LocalUserSettings
import com.protonvpn.android.telemetry.FakeIsCredentiallessUpsellVerificationExperimentEnabled
import com.protonvpn.android.telemetry.TelemetryEventData
import com.protonvpn.android.telemetry.TelemetryFlowHelper
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.UpgradeTelemetry
import com.protonvpn.android.telemetry.UpgradeTrigger
import com.protonvpn.android.telemetry.experiments.ExperimentEnrollmentPrefs
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.android.ui.planupgrade.PaymentRecurrence
import com.protonvpn.android.ui.planupgrade.PlanCycle
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel.State
import com.protonvpn.android.ui.planupgrade.usecase.CycleInfo
import com.protonvpn.android.ui.planupgrade.usecase.GetUpgradeDialogPlansConfig
import com.protonvpn.android.ui.planupgrade.usecase.LoadPlansConfig
import com.protonvpn.android.ui.planupgrade.usecase.LoadSubscriptionPlans
import com.protonvpn.android.utils.Constants
import com.protonvpn.android.utils.formatPrice
import com.protonvpn.mocks.FakeCommonDimensions
import com.protonvpn.mocks.TestTelemetryReporter
import com.protonvpn.test.shared.ApiNotificationTestHelper.mockOffer
import com.protonvpn.test.shared.MockSharedPreferencesProvider
import com.protonvpn.test.shared.TestCurrentUserProvider
import com.protonvpn.test.shared.TestIapConstants
import com.protonvpn.test.shared.TestVpnUser
import com.protonvpn.test.shared.createOffer
import com.protonvpn.test.shared.createOffersWithDiscount
import com.protonvpn.test.shared.createProduct
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.impl.annotations.MockK
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.proton.android.payment.exception.PaymentException
import me.proton.android.payment.exception.PaymentExceptionCode
import me.proton.android.payment.product.fake.FakeGetProducts
import me.proton.android.payment.purchase.fake.FakeObserveSessionState
import me.proton.android.payment.purchase.fake.FakePurchaseProduct
import me.proton.android.payment.purchase.model.SessionState
import me.proton.android.payment.purchase.sampledata.ReconciledPurchaseSampleData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class UpgradeDialogViewModelTests {

    @get:Rule
    val rule = InstantTaskExecutorRule()

    @MockK
    private lateinit var mockSaveMmpEvent: SaveMmpEvent

    private lateinit var testScope: TestScope
    private lateinit var getUpgradeDialogPlansConfig: GetUpgradeDialogPlansConfig
    private lateinit var viewModel: UpgradeDialogViewModel
    private lateinit var loadSubscriptionPlans: LoadSubscriptionPlans
    private lateinit var testGetProducts: FakeGetProducts
    private lateinit var testPurchaseProduct: FakePurchaseProduct
    private lateinit var testObservePurchaseState: FakeObserveSessionState
    private lateinit var testTelemetry: TestTelemetryReporter

    private lateinit var appMovedToBackground: MutableSharedFlow<Unit>
    private var loadPlansError: Throwable? = null
    private var loadPlansDelay: Duration = Duration.ZERO

    private var isInAppAllowed = true
    private var awaitInAppAllowedCheck: suspend () -> Unit = {}
    private var awaitNotificationsUpdate: suspend () -> Unit = {}
    private lateinit var activeNotifications: MutableStateFlow<List<ApiNotification>>
    private val testPlanName = "myplan"

    @Before
    fun setup() {
        MockKAnnotations.init(this)
        val testDispatcher = UnconfinedTestDispatcher()
        testScope = TestScope(testDispatcher)
        Dispatchers.setMain(testDispatcher)
        Locale.setDefault(Locale.US)

        testGetProducts = FakeGetProducts()
        testPurchaseProduct = FakePurchaseProduct()
        testObservePurchaseState = FakeObserveSessionState()
        testObservePurchaseState.emit(SessionState.Idle)
        isInAppAllowed = true
        testGetProducts.setProductsToReturn(listOf(createProduct(testPlanName, testPlanName)))
        val currentUser = CurrentUser(TestCurrentUserProvider(TestVpnUser.create(maxTier = 0)))
        loadSubscriptionPlans = LoadSubscriptionPlans(
            getProductsLazy = { testGetProducts },
        )
        testTelemetry = TestTelemetryReporter()
        val telemetryFlowHelper = TelemetryFlowHelper(testScope.backgroundScope, testTelemetry)
        val upgradeTelemetry = UpgradeTelemetry(
            mainScope = testScope.backgroundScope,
            commonDimensions = FakeCommonDimensions(emptyMap()),
            currentUser = currentUser,
            clock = { testScope.currentTime },
            telemetryHelperLazy = { telemetryFlowHelper },
            isCredentiallessUpsellVerificationExperimentEnabled =
                FakeIsCredentiallessUpsellVerificationExperimentEnabled(false),
            installationId = { "installation" },
            experimentEnrollmentPrefs = ExperimentEnrollmentPrefs(MockSharedPreferencesProvider()),
            effectiveCurrentUserSettings = EffectiveCurrentUserSettings(testScope.backgroundScope, flowOf(LocalUserSettings.Default)),
        )
        coEvery { mockSaveMmpEvent(eventType = any()) } returns Unit

        activeNotifications = MutableStateFlow(emptyList())
        getUpgradeDialogPlansConfig = GetUpgradeDialogPlansConfig(
            isInAppUpgradeAllowed = { awaitInAppAllowedCheck(); isInAppAllowed },
            activeOnboardingNotificationsFlow = activeNotifications.map { it.filter { it.type == ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING }},
            activeNonOnboardingNotificationsFlow = activeNotifications.map { it.filter { it.type != ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING }},
            awaitNotificationsUpdate = { awaitNotificationsUpdate() },
            isOfferEligible = { loadSubscriptionPlans(it).isNotEmpty() },
        )
        appMovedToBackground = MutableSharedFlow()
        loadPlansError = null
        loadPlansDelay = Duration.ZERO
        viewModel = UpgradeDialogViewModel(
            currentUser = currentUser,
            upgradeTelemetry = upgradeTelemetry,
            getUpgradeDialogPlansConfig = getUpgradeDialogPlansConfig,
            loadSubscriptionPlans = { selection ->
                delay(loadPlansDelay)
                loadPlansError?.let { throw it }
                loadSubscriptionPlans(selection)
            },
            purchaseProduct = testPurchaseProduct,
            observePaymentSessionState = testObservePurchaseState,
            userPlanManager = mockk(relaxed = true),
            saveMmpEvent = mockSaveMmpEvent,
            clock = { testScope.currentTime },
            appMovedToBackground = appMovedToBackground,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load default plan and purchase`() = testScope.runTest {
        coEvery { mockSaveMmpEvent(any()) } returns Unit

        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        viewModel.fullPanelState.test {
            val loadedState = awaitItem()
            assertIs<State.PurchaseReady>(loadedState.upgradeState)
            val loadedPlan = loadedState.upgradeState.selectedPlan
            assertEquals("myplan", loadedPlan.planName)
            assertFalse(loadedState.upgradeState.inProgress)
            assertEquals(PaymentCycle.Month(1), loadedState.selectedCycle)

            // Fail before succeeding
            val error = SessionState.Purchasing.Terminal.Failure(PaymentException.NetworkError(1, Exception()))
            testPurchaseProduct.setResult(Result.success(error))
            testObservePurchaseState.emit(SessionState.Purchasing.InFlight.Purchasing)
            loadedState.onPayClicked(mockk())
            assertTrue(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)
            testObservePurchaseState.emit(error)
            assertFalse(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)
            testObservePurchaseState.emit(SessionState.Idle)

            // Try again and succeed
            testPurchaseProduct.setResult(Result.success(SessionState.Purchasing.Terminal.ReadyToReconcile))
            // Note: the state can't be Idle here because it's treated as a terminal state by UpdateDialogViewModel.
            testObservePurchaseState.emit(SessionState.Purchasing.InFlight.Purchasing)
            loadedState.onPayClicked(mockk())
            assertTrue(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)

            val purchase = ReconciledPurchaseSampleData.create(planId = testPlanName)
            testObservePurchaseState.emit(
                SessionState.Reconciling.Terminal.Success(purchase)
            )
            assertEquals(
                State.PurchaseSuccess(purchase.orderId, "myplan", PaymentCycle.Month(1), "EUR"),
                awaitItem().upgradeState
            )

            val expectedMmpEventType = MmpEventType.Subscription(
                subscriptionDetails = MmpEvent.SubscriptionDetails(
                    price = 0L,
                    currency = "EUR",
                    cycle = 1,
                    planName = "myplan",
                    couponCode = null,
                    transactionId = purchase.orderId,
                    isFirstPurchase = null,
                    isFreeToPaid = null,
                )
            )
            coVerify(exactly = 1) { mockSaveMmpEvent.invoke(expectedMmpEventType) }
        }
    }

    @Test
    fun `when purchase is canceled then progress ends and no error is shown`() = testScope.runTest {
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        viewModel.fullPanelState.test {
            val loadedState = awaitItem()
            assertIs<State.PurchaseReady>(loadedState.upgradeState)

            testPurchaseProduct.setResult(Result.success(SessionState.Purchasing.Terminal.Canceled))
            testObservePurchaseState.emit(SessionState.Purchasing.InFlight.Purchasing)
            loadedState.onPayClicked(mockk())
            assertTrue(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)

            testObservePurchaseState.emit(SessionState.Purchasing.Terminal.Canceled)
            assertFalse(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)
            assertTrue(viewModel.eventErrorMessage.tryReceive().isFailure)
        }
    }

    @Test
    fun `in-app payments disabled`() = testScope.runTest {
        isInAppAllowed = false
        viewModel.upgradeState.test {
            viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
            assertIs<State.UpgradeDisabled>(expectMostRecentItem())
        }
    }

    @Test
    fun `state stays Initializing until it is known whether upgrade is allowed`() = testScope.runTest {
        val inAppAllowedCheck = CompletableDeferred<Unit>()
        awaitInAppAllowedCheck = { inAppAllowedCheck.await() }
        isInAppAllowed = false
        viewModel.upgradeState.test {
            assertEquals(State.Initializing, awaitItem())
            viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
            expectNoEvents()

            inAppAllowedCheck.complete(Unit)
            assertEquals(State.UpgradeDisabled(false), awaitItem())
        }
    }

    @Test
    fun `plans loading state emitted only after upgrade is known to be allowed`() = testScope.runTest {
        val notificationsUpdate = CompletableDeferred<Unit>()
        awaitNotificationsUpdate = { notificationsUpdate.await() }
        viewModel.upgradeState.test {
            assertEquals(State.Initializing, awaitItem())
            viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
            assertIs<State.LoadingPlans>(awaitItem())

            notificationsUpdate.complete(Unit)
            assertIs<State.PurchaseReady>(awaitItem())
        }
    }

    @Test
    fun `show error on plan load fail`() = testScope.runTest {
        testGetProducts.setProductsToReturn(emptyList())
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        val state = viewModel.upgradeState.first()
        assertIs<State.LoadError>(state)
        val error = viewModel.eventErrorMessage.receiveCatching().getOrNull()
        assertEquals(R.string.error_fetching_prices, error?.messageRes)
    }

    @Test
    fun `calculate price info with and without savings`() = testScope.runTest {
        val cycleMonthly = PlanCycle(PaymentCycle.Month(1), PaymentRecurrence.Finite(1))
        val cycleYearly = PlanCycle(PaymentCycle.Year(1), PaymentRecurrence.Infinite)
        val priceInfo = UpgradeDialogViewModel.calculatePriceInfos(
            "vpn2022",
            "USD",
            listOf(
                CycleInfo(cycleMonthly, "m", "$testPlanName-m", emptyList(), 10_00, 15_00),
                CycleInfo(cycleYearly, "y", "$testPlanName-y", emptyList(), 100_00, 100_00),
            ),
            withSavePercent = true,
        )
        assertEquals(
            // Checks also the descending order by the cycle length in the list.
            listOf(
                UpgradeDialogViewModel.CycleViewInfo(
                    productId = "y",
                    offerToken = "$testPlanName-y",
                    cycle = cycleYearly,
                    priceInfo = UpgradeDialogViewModel.PriceInfo(
                        formattedPrice = formatPrice(100.0, "USD"),
                        savePercent = -44,
                        formattedPerMonthPrice = formatPrice(8.33, "USD"),
                        formattedRenewPrice = formatPrice(100.0, "USD"),
                        hasDiscountPrice = false,
                    )
                ),
                UpgradeDialogViewModel.CycleViewInfo(
                    productId = "m",
                    offerToken = "$testPlanName-m",
                    cycle = cycleMonthly,
                    priceInfo = UpgradeDialogViewModel.PriceInfo(
                        formattedPrice = formatPrice(10.0, "USD"),
                        savePercent = -33,
                        formattedRenewPrice = formatPrice(15.0, "USD"),
                        hasDiscountPrice = true,
                    )
                ),
            ),
            priceInfo.toList()
        )
    }

    @Test
    fun `plan order matches the order of plan names to loadPlans`() = testScope.runTest {
        val products = listOf(
            createProduct("p1_1", "plan1", listOf(createOffer(PaymentCycle.Month(1), listOf(1_00)))),
            createProduct("p2_1", "plan2", listOf(createOffer(PaymentCycle.Month(1), listOf(1_00)))),
            createProduct("p1_12", "plan1", listOf(createOffer(PaymentCycle.Year(1), listOf(10_00)))),
        )
        testGetProducts.setProductsToReturn(products)
        viewModel.loadBuiltinUpsellPlans(listOf("plan2", "plan1"))
        assertPlanNames(listOf("plan2", "plan1"), viewModel.upgradeState.first())
    }

    @Test
    fun `WHEN prices are loaded THEN upsell_price_display is reported`() = testScope.runTest {
        val offer = createOffer(PaymentCycle.Month(1), listOf(99), tags = listOf("notification"))
        val products = listOf(
            createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, listOf(offer)),
            createProduct("bundle_1", Constants.CURRENT_BUNDLE_PLAN, listOf(offer)),
        )
        testGetProducts.setProductsToReturn(products)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                type = ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = null,
                baseOfferTag = "notification",
                reference = "notificationRef"
            )
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        advanceUntilIdle()

        val event = testTelemetry.collectedEvents.lastOrNull()
        assertEquals("upsell_price_display", event?.eventName)
        assertEquals("false", event?.dimensions["has_intro_price"])
        assertEquals("notificationRef", event?.dimensions["reference"])
        assertEquals("<1s", event?.dimensions["time_to_price"])
    }

    @Test
    fun `when prices fail to load and app goes to background then the reason is reported`() = testScope.runTest {
        loadPlansError = PaymentException.StoreError(PaymentExceptionCode.STORE_UNAVAILABLE, Exception())
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        appMovedToBackground.emit(Unit)
        advanceUntilIdle()

        val event = testTelemetry.collectedEvents.last()
        assertEquals("upsell_price_not_displayed", event.eventName)
        assertEquals("store_unavailable", event.dimensions["price_not_displayed_reason"])
        assertEquals(PaymentExceptionCode.STORE_UNAVAILABLE.toString(), event.dimensions["error_code"])
    }

    @Test
    fun `when plans have no prices and screen is closed then missing_prices is reported`() = testScope.runTest {
        testGetProducts.setProductsToReturn(emptyList())
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        clearViewModel()
        advanceUntilIdle()

        val event = testTelemetry.collectedEvents.last()
        assertEquals("upsell_price_not_displayed", event.eventName)
        assertEquals("missing_prices", event.dimensions["price_not_displayed_reason"])
        assertEquals("n/a", event.dimensions["error_code"])
    }

    @Test
    fun `when upgrade is disabled and app goes to background then purchases_disabled is reported`() =
        testScope.runTest {
            isInAppAllowed = false
            viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
            appMovedToBackground.emit(Unit)
            advanceUntilIdle()

            val event = testTelemetry.collectedEvents.last()
            assertEquals("upsell_price_not_displayed", event.eventName)
            assertEquals("purchases_disabled", event.dimensions["price_not_displayed_reason"])
        }

    @Test
    fun `when screen is closed while prices are loading then closed_early is reported`() = testScope.runTest {
        loadPlansDelay = 10.seconds
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        advanceTimeBy(2.seconds)
        clearViewModel()
        advanceUntilIdle()

        val event = testTelemetry.collectedEvents.last()
        assertEquals("upsell_price_not_displayed", event.eventName)
        assertEquals("closed_early", event.dimensions["price_not_displayed_reason"])
        assertEquals("1-3s", event.dimensions["time_to_price"])
    }

    @Test
    fun `upsell_price_not_displayed is reported only once per screen`() = testScope.runTest {
        loadPlansError = PaymentException.NetworkError(PaymentExceptionCode.NETWORK_UNREACHABLE, Exception())
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        appMovedToBackground.emit(Unit)
        appMovedToBackground.emit(Unit)
        clearViewModel()
        advanceUntilIdle()

        val notDisplayedEvents = testTelemetry.collectedEvents.filter { it.eventName == "upsell_price_not_displayed" }
        assertEquals(1, notDisplayedEvents.size)
        assertEquals("network_error", notDisplayedEvents.first().dimensions["price_not_displayed_reason"])
    }

    @Test
    fun `when prices load after a failed attempt then only upsell_price_display is reported`() = testScope.runTest {
        loadPlansError = PaymentException.NetworkError(PaymentExceptionCode.NETWORK_UNREACHABLE, Exception())
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        loadPlansError = null
        viewModel.reloadPlans()
        appMovedToBackground.emit(Unit)
        clearViewModel()
        advanceUntilIdle()

        val eventNames = testTelemetry.collectedEvents.map { it.eventName }
        assertEquals(listOf("upsell_display", "upsell_price_display"), eventNames)
    }

    @Test
    fun `when screen is closed before the upgrade flow starts then nothing is reported`() = testScope.runTest {
        // E.g. the first paywall after login waits for the notifications update.
        val notificationsUpdate = CompletableDeferred<Unit>()
        awaitNotificationsUpdate = { notificationsUpdate.await() }
        viewModel.loadBuiltinUpsellPlans(listOf(testPlanName))
        clearViewModel()
        advanceUntilIdle()

        assertEquals(emptyList<TelemetryEventData>(), testTelemetry.collectedEvents)
    }

    private fun clearViewModel() {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
        }
        ViewModelProvider(store, factory)[UpgradeDialogViewModel::class.java]
        store.clear()
    }

    @Test
    fun `GIVEN notifications for builtin upsells WHEN loading plans THEN offer is overridden by notification`() = testScope.runTest {
        setupProductWithIntroAndCustomDiscount(
            introPrice = 99,
            customDiscountPrice = 199,
            basePrice = 499,
            customDiscountTag = "notification"
        )
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, "notification")
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN))
        runCurrent()

        val state = viewModel.upgradeState.first()
        assertIs<State.PurchaseReady>(state)
        assertEquals(listOf("€1.99"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
        assertEquals(listOf("€4.99"), state.selectedPlan.cycles.map { it.priceInfo.formattedRenewPrice })
    }

    @Test
    fun `GIVEN notifications for builtin upsells but no offer WHEN loading plans THEN default offer is loaded`() = testScope.runTest {
        setupProductWithIntroAndCustomDiscount(
            introPrice = 99,
            customDiscountPrice = 199,
            basePrice = 499,
            customDiscountTag = "other"
        )
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, "notification")
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN))
        runCurrent()

        val state = viewModel.upgradeState.first()
        assertIs<State.PurchaseReady>(state)
        assertEquals(listOf("€0.99"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
        assertEquals(listOf("€4.99"), state.selectedPlan.cycles.map { it.priceInfo.formattedRenewPrice })
        val config = getUpgradeDialogPlansConfig.forBuiltinUpsell(
            ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
            listOf(Constants.CURRENT_PLUS_PLAN)
        )
        assertNull(config.notificationReference)
        assertNull(config.notificationId)
    }

    @Test
    fun `GIVEN notification for builtin upsell WHEN get plans config THEN notification reference is provided`() = testScope.runTest {
        setupProductWithIntroAndCustomDiscount(
            introPrice = 99,
            customDiscountPrice = 199,
            basePrice = 499,
            customDiscountTag = "notification"
        )
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                "notification",
                reference = "notification-reference"
            )
        )

        val config = getUpgradeDialogPlansConfig.forBuiltinUpsell(
            ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
            listOf(Constants.CURRENT_PLUS_PLAN)
        )
        assertEquals("notification-reference", config.notificationReference)
    }

    @Test
    fun `GIVEN notification for builtin upsell for base offer WHEN loading plans THEN base prices are loaded`() = testScope.runTest {
        val monthlyOffers = createOffersWithDiscount(PaymentCycle.Month(1), 5_00, 10_00)
        val yearlyOffers = createOffersWithDiscount(PaymentCycle.Year(1), 20_00, 80_00)
        val monthlyProduct = createProduct("monthly", Constants.CURRENT_PLUS_PLAN, monthlyOffers)
        val yearlyProduct = createProduct("yearly", Constants.CURRENT_PLUS_PLAN, yearlyOffers)

        testGetProducts.setProductsToReturn(listOf(monthlyProduct, yearlyProduct))

        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = null,
                baseOfferTag = TestIapConstants.BASE_PLAN_TAG,
                reference = "base-ref",
            )
        )

        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN))
        runCurrent()

        val state = viewModel.upgradeState.first()
        assertIs<State.PurchaseReady>(state)
        assertEquals(listOf("€80.00", "€10.00"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
    }

    @Test
    fun `GIVEN notification for builtin upsell for incorrect base offer WHEN loading plans THEN default offer is loaded`() = testScope.runTest {
        val offers = createOffersWithDiscount(PaymentCycle.Month(1), 5_00, 10_00)
        val product = createProduct("plus", Constants.CURRENT_PLUS_PLAN, offers)
        testGetProducts.setProductsToReturn(listOf(product))

        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = null,
                baseOfferTag = "invalid-tag",
                reference = "base-ref",
            )
        )

        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN))
        runCurrent()

        val state = viewModel.upgradeState.first()
        assertIs<State.PurchaseReady>(state)
        assertEquals(listOf("€5.00"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
    }

    @Test
    fun `when promo offer has products for several plans then only Plus and Unlimited are shown, Plus first`() = testScope.runTest {
        val tag = "promo"
        fun promoOffers() = listOf(
            createOffer(PaymentCycle.Month(1), listOf(10_00)),
            createOffer(PaymentCycle.Month(1), listOf(5_00, 10_00), tags = listOf(tag)),
        )
        testGetProducts.setProductsToReturn(listOf(
            createProduct("unlimited_1", Constants.CURRENT_BUNDLE_PLAN, promoOffers()),
            createProduct("other_1", "other", promoOffers()),
            createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, promoOffers()),
        ))
        viewModel.loadPlansForNotification(
            NotificationIapParams(LoadPlansConfig.WithOfferTag(tag, null), preselectedCycle = null),
            shouldReportTelemetry = false,
            UpgradeSource.PROMO_OFFER,
            UpgradeTrigger.PROMO_OFFER_POPUP,
            notificationReference = null,
        )
        runCurrent()

        val state = viewModel.upgradeState.first()
        assertPlanNames(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN), state)
        assertEquals(Constants.CURRENT_PLUS_PLAN, assertIs<State.PurchaseReady>(state).selectedPlan.planName)
    }

    @Test
    fun `when promo offer has neither Plus nor Unlimited then its plans are shown`() = testScope.runTest {
        val tag = "promo"
        testGetProducts.setProductsToReturn(listOf(
            createProduct(
                "other_1",
                "other",
                listOf(
                    createOffer(PaymentCycle.Month(1), listOf(10_00)),
                    createOffer(PaymentCycle.Month(1), listOf(5_00, 10_00), tags = listOf(tag)),
                )
            ),
        ))
        viewModel.loadPlansForNotification(
            NotificationIapParams(LoadPlansConfig.WithOfferTag(tag, null), preselectedCycle = null),
            shouldReportTelemetry = false,
            UpgradeSource.PROMO_OFFER,
            UpgradeTrigger.PROMO_OFFER_POPUP,
            notificationReference = null,
        )
        runCurrent()

        assertPlanNames(listOf("other"), viewModel.upgradeState.first())
    }

    @Test
    fun `when there are no Unlimited products then only Plus is loaded`() = testScope.runTest {
        testGetProducts.setProductsToReturn(listOf(
            createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(10_00)))),
        ))
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        assertPlanNames(listOf(Constants.CURRENT_PLUS_PLAN), viewModel.upgradeState.first())
    }

    @Test
    fun `when switching plans then selected cycle is kept`() = testScope.runTest {
        fun offers() = listOf(
            createOffer(PaymentCycle.Year(1), listOf(80_00)),
            createOffer(PaymentCycle.Month(1), listOf(10_00)),
        )
        testGetProducts.setProductsToReturn(
            offers().map { createProduct("plus", Constants.CURRENT_PLUS_PLAN, listOf(it)) } +
                offers().map { createProduct("unlimited", Constants.CURRENT_BUNDLE_PLAN, listOf(it)) }
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        viewModel.fullPanelState.test {
            val loadedState = awaitItem()
            val upgradeState = assertIs<State.PurchaseReady>(loadedState.upgradeState)
            assertEquals(Constants.CURRENT_PLUS_PLAN, upgradeState.selectedPlan.planName)
            loadedState.onCycleSelected(PaymentCycle.Month(1))
            assertEquals(PaymentCycle.Month(1), awaitItem().selectedCycle)

            viewModel.selectPlan(upgradeState.allPlans[1])
            val switchedState = expectMostRecentItem()
            assertEquals(
                Constants.CURRENT_BUNDLE_PLAN,
                assertIs<State.PurchaseReady>(switchedState.upgradeState).selectedPlan.planName
            )
            assertEquals(PaymentCycle.Month(1), switchedState.selectedCycle)
        }
    }

    @Test
    fun `when purchase is in progress then plan can't be changed`() = testScope.runTest {
        setPlusAndUnlimitedProducts()
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        viewModel.fullPanelState.test {
            val loadedState = expectMostRecentItem()
            val (_, unlimited) = assertIs<State.PurchaseReady>(loadedState.upgradeState).allPlans

            testPurchaseProduct.setResult(Result.success(SessionState.Purchasing.Terminal.ReadyToReconcile))
            testObservePurchaseState.emit(SessionState.Purchasing.InFlight.Purchasing)
            loadedState.onPayClicked(mockk())
            assertTrue(assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState).inProgress)

            viewModel.selectPlan(unlimited)
            val state = assertIs<State.PurchaseReady>(viewModel.fullPanelState.value.upgradeState)
            assertEquals(Constants.CURRENT_PLUS_PLAN, state.selectedPlan.planName)
            assertTrue(state.inProgress)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when plans are reloaded then selected plan is kept`() = testScope.runTest {
        setPlusAndUnlimitedProducts()
        val planNames = listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN)
        viewModel.loadBuiltinUpsellPlans(planNames)
        viewModel.fullPanelState.test {
            val loadedState = assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState)
            viewModel.selectPlan(loadedState.allPlans[1])
            expectMostRecentItem()

            // E.g. the activity is recreated.
            viewModel.loadBuiltinUpsellPlans(planNames)

            val reloadedState = expectMostRecentItem()
            assertEquals(
                Constants.CURRENT_BUNDLE_PLAN,
                assertIs<State.PurchaseReady>(reloadedState.upgradeState).selectedPlan.planName
            )
            assertEquals(1, reloadedState.displayedPlans.selectedPlanIndex)
        }
    }

    // Plans are kept the same way while they are reloaded (LoadingPlans), but with the fakes the loading state is
    // replaced before it can be observed.
    @Test
    fun `after successful purchase displayed plans are kept`() = testScope.runTest {
        setPlusAndUnlimitedProducts()
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        viewModel.fullPanelState.test {
            val loadedState = assertIs<State.PurchaseReady>(expectMostRecentItem().upgradeState)
            viewModel.selectPlan(loadedState.allPlans[1])
            val selectedState = expectMostRecentItem()

            testPurchaseProduct.setResult(Result.success(SessionState.Purchasing.Terminal.ReadyToReconcile))
            testObservePurchaseState.emit(SessionState.Purchasing.InFlight.Purchasing)
            selectedState.onPayClicked(mockk())
            val purchase = ReconciledPurchaseSampleData.create(planId = Constants.CURRENT_BUNDLE_PLAN)
            testObservePurchaseState.emit(SessionState.Reconciling.Terminal.Success(purchase))

            val successState = expectMostRecentItem()
            assertIs<State.PurchaseSuccess>(successState.upgradeState)
            assertEquals(
                listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN),
                successState.displayedPlans.plans.map { it.planName }
            )
            assertEquals(1, successState.displayedPlans.selectedPlanIndex)
        }
    }

    @Test
    fun `GIVEN padlock campaign discount only for Unlimited WHEN loading plans THEN only discounted Unlimited is shown`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = null, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, tag)
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertPlanNames(listOf(Constants.CURRENT_BUNDLE_PLAN), state)
        assertEquals(listOf("€10.00"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
    }

    @Test
    fun `GIVEN padlock campaign discount for Unlimited and base offer for both WHEN loading plans THEN discounted Unlimited is selected`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = null, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = tag,
                baseOfferTag = TestIapConstants.BASE_PLAN_TAG
            )
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertPlanNames(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN), state)
        val (plus, unlimited) = state.allPlans
        assertEquals(listOf("€10.00"), plus.cycles.map { it.priceInfo.formattedPrice })
        assertEquals(listOf(true), unlimited.cycles.map { it.priceInfo.hasDiscountPrice })
        assertEquals(Constants.CURRENT_BUNDLE_PLAN, state.selectedPlan.planName)
    }

    @Test
    fun `GIVEN padlock campaign discount only for some cycles WHEN loading plans THEN only these cycles are shown`() = testScope.runTest {
        val tag = "notification"
        testGetProducts.setProductsToReturn(listOf(
            createProduct(
                "plus_1",
                Constants.CURRENT_PLUS_PLAN,
                listOf(
                    createOffer(PaymentCycle.Month(1), listOf(10_00)),
                    createOffer(PaymentCycle.Month(1), listOf(5_00, 10_00), tags = listOf(tag)),
                )
            ),
            createProduct("plus_12", Constants.CURRENT_PLUS_PLAN, createOffersWithDiscount(PaymentCycle.Year(1), 50_00, 100_00)),
        ))
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, tag)
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertEquals(listOf("€5.00"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
    }

    @Test
    fun `GIVEN paywall campaign discount only for Unlimited WHEN loading plans THEN only Unlimited is shown`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = null, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING, tag)
        )
        viewModel.loadBuiltinUpsellPlans(
            listOf(Constants.CURRENT_PLUS_PLAN),
            notificationType = ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING,
            campaignPlanNames = listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN),
        )
        runCurrent()

        assertPlanNames(listOf(Constants.CURRENT_BUNDLE_PLAN), viewModel.upgradeState.first())
    }

    @Test
    fun `GIVEN campaign discount only for Unlimited WHEN loading plans restricted to Plus THEN default offer is shown`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = null, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, tag)
        )
        viewModel.loadBuiltinUpsellPlans(
            supportedPlanNames = listOf(Constants.CURRENT_PLUS_PLAN),
            campaignPlanNames = listOf(Constants.CURRENT_PLUS_PLAN)
        )
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertPlanNames(listOf(Constants.CURRENT_PLUS_PLAN), state)
        assertEquals(listOf("€10.00"), state.selectedPlan.cycles.map { it.priceInfo.formattedPrice })
    }

    @Test
    fun `GIVEN padlock campaign discount for both plans WHEN loading plans THEN Plus is selected`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = tag, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK, tag)
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertEquals(Constants.CURRENT_PLUS_PLAN, state.selectedPlan.planName)
    }

    @Test
    fun `GIVEN no campaign and intro price only for Unlimited WHEN loading plans THEN Plus is selected`() = testScope.runTest {
        setPlusAndUnlimitedProductsWithDiscount(
            plusDiscountTag = null,
            unlimitedDiscountTag = TestIapConstants.INTRO_PRICE_TAG
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertTrue(state.allPlans[1].cycles.single().priceInfo.hasDiscountPrice)
        assertEquals(Constants.CURRENT_PLUS_PLAN, state.selectedPlan.planName)
    }

    @Test
    fun `GIVEN padlock campaign discount only for Unlimited WHEN user selects Plus and plans are reloaded THEN Plus is kept`() = testScope.runTest {
        val tag = "notification"
        setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag = null, unlimitedDiscountTag = tag)
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = tag,
                baseOfferTag = TestIapConstants.BASE_PLAN_TAG
            )
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()
        val loadedState = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertEquals(Constants.CURRENT_BUNDLE_PLAN, loadedState.selectedPlan.planName)
        viewModel.selectPlan(loadedState.allPlans[0])

        viewModel.reloadPlans()
        runCurrent()

        val state = assertIs<State.PurchaseReady>(viewModel.upgradeState.first())
        assertEquals(Constants.CURRENT_PLUS_PLAN, state.selectedPlan.planName)
    }

    @Test
    fun `GIVEN padlock campaign base offer only for Unlimited WHEN loading plans THEN only Unlimited is loaded`() = testScope.runTest {
        val baseTag = "unlimited-base"
        testGetProducts.setProductsToReturn(listOf(
            createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(10_00)))),
            createProduct(
                "unlimited_1",
                Constants.CURRENT_BUNDLE_PLAN,
                listOf(createOffer(PaymentCycle.Month(1), listOf(20_00), tags = listOf(baseTag)))
            ),
        ))
        activeNotifications.value = listOf(
            createUpgradeOverrideNotification(
                ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
                offerTag = null,
                baseOfferTag = baseTag,
            )
        )
        viewModel.loadBuiltinUpsellPlans(listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN))
        runCurrent()

        assertPlanNames(listOf(Constants.CURRENT_BUNDLE_PLAN), viewModel.upgradeState.first())
    }

    private fun setPlusAndUnlimitedProducts() {
        testGetProducts.setProductsToReturn(listOf(
            createProduct("plus", Constants.CURRENT_PLUS_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(10_00)))),
            createProduct(
                "unlimited", Constants.CURRENT_BUNDLE_PLAN, listOf(createOffer(PaymentCycle.Month(1), listOf(20_00)))
            ),
        ))
    }

    private fun setPlusAndUnlimitedProductsWithDiscount(plusDiscountTag: String?, unlimitedDiscountTag: String?) {
        fun offers(basePrice: Int, discountTag: String?) = listOfNotNull(
            createOffer(PaymentCycle.Month(1), listOf(basePrice)),
            discountTag?.let { createOffer(PaymentCycle.Month(1), listOf(basePrice / 2, basePrice), tags = listOf(it)) },
        )
        testGetProducts.setProductsToReturn(listOf(
            createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, offers(10_00, plusDiscountTag)),
            createProduct("unlimited_1", Constants.CURRENT_BUNDLE_PLAN, offers(20_00, unlimitedDiscountTag)),
        ))
    }

    private fun assertPlanNames(expected: List<String>, state: State) {
        assertIs<State.PurchaseReady>(state)
        assertEquals(expected, state.allPlans.map { it.planName })
    }

    private fun setupProductWithIntroAndCustomDiscount(
        introPrice: Int,
        customDiscountPrice: Int,
        basePrice: Int,
        customDiscountTag: String
    ) {
        val defaultOffers = createOffersWithDiscount(PaymentCycle.Month(1), introPrice, basePrice)
        val notificationOffer = createOffer(PaymentCycle.Month(1), listOf(customDiscountPrice, basePrice), tags = listOf(customDiscountTag))
        val offers = defaultOffers + notificationOffer
        val products = listOf(createProduct("plus_1", Constants.CURRENT_PLUS_PLAN, offers))
        testGetProducts.setProductsToReturn(products)
    }

    private fun createUpgradeOverrideNotification(
        type: Int,
        offerTag: String?,
        baseOfferTag: String? = null,
        reference: String? = offerTag,
    ) = mockOffer(
        id = "id",
        type = type,
        reference = reference,
        panel = ApiNotificationOfferPanel(
            iapProductDetails = ApiNotificationProductDetails(
                ApiNotificationProductDetailsGoogle(offerTag = offerTag, baseOfferTag = baseOfferTag)
            )
        )
    )
}

private fun UpgradeDialogViewModel.loadBuiltinUpsellPlans(
    supportedPlanNames: List<String>,
    notificationType: Int = ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
    campaignPlanNames: List<String> = supportedPlanNames,
) =
    loadBuiltinUpsellPlans(
        notificationType,
        supportedPlanNames,
        shouldReportTelemetry = true,
        UpgradeSource.COUNTRIES,
        UpgradeTrigger.COUNTRY_SELECTION,
        countryId = null,
        campaignPlanNames = campaignPlanNames,
    )
