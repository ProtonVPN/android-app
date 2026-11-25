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

package com.protonvpn.app.telemetry

import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.settings.data.EffectiveCurrentUserSettings
import com.protonvpn.android.settings.data.LocalUserSettings
import com.protonvpn.android.telemetry.DefaultCommonDimensions
import com.protonvpn.android.telemetry.DefaultTelemetryReporter
import com.protonvpn.android.telemetry.FakeIsCredentiallessUpsellVerificationExperimentEnabled
import com.protonvpn.android.telemetry.PriceNotDisplayedReason
import com.protonvpn.android.telemetry.Telemetry
import com.protonvpn.android.telemetry.TelemetryFlowHelper
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.UpgradeTelemetry
import com.protonvpn.android.telemetry.UpgradeTrigger
import com.protonvpn.android.telemetry.experiments.ExperimentEnrollmentPrefs
import com.protonvpn.android.ui.home.ServerListUpdaterPrefs
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.android.ui.planupgrade.UpgradeFlowType
import com.protonvpn.android.vpn.VpnStateMonitor
import com.protonvpn.test.shared.MockSharedPreferencesProvider
import com.protonvpn.test.shared.TestCurrentUserProvider
import com.protonvpn.test.shared.TestUser
import com.protonvpn.test.shared.createAccountUser
import io.mockk.MockKAnnotations
import io.mockk.MockKAssertScope
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.just
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.proton.core.auth.test.fake.FakeIsCredentialLessEnabled
import me.proton.core.domain.entity.UserId
import me.proton.core.user.domain.entity.Type
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class UpgradeTelemetryTests {

    @MockK
    private lateinit var mockTelemetry: Telemetry

    private var fakeTime: Long = 0L // It's not related to test scheduler's clock.
    private lateinit var testScope: TestScope
    private lateinit var testUserProvider: TestCurrentUserProvider
    private lateinit var experimentFF: FakeIsCredentiallessUpsellVerificationExperimentEnabled
    private var installationId = INSTALLATION_ID_B
    private lateinit var experimentEnrollmentPrefs: ExperimentEnrollmentPrefs
    private lateinit var currentUser: CurrentUser
    private lateinit var commonDimensions: DefaultCommonDimensions
    private lateinit var userSettingsFlow: MutableStateFlow<LocalUserSettings>
    private val freeVpnUserAbControl = TestUser.freeUser.vpnUser.copy(userId = UserId("id1"))

    private lateinit var upgradeTelemetry: UpgradeTelemetry

    @Before
    fun setup() {
        MockKAnnotations.init(this)
        testScope = TestScope(UnconfinedTestDispatcher())
        fakeTime = 0

        every { mockTelemetry.event(UPSELL_GROUP, any(), any(), any()) } just runs
        every { mockTelemetry.event(EXPERIMENT_GROUP, any(), any(), any()) } just runs

        experimentFF = FakeIsCredentiallessUpsellVerificationExperimentEnabled(false)
        installationId = INSTALLATION_ID_B

        testUserProvider = TestCurrentUserProvider(freeVpnUserAbControl, createAccountUser(createdAtUtc = 100L))
        currentUser = CurrentUser(testUserProvider)
        experimentEnrollmentPrefs = ExperimentEnrollmentPrefs(MockSharedPreferencesProvider())
        userSettingsFlow = MutableStateFlow(LocalUserSettings.Default)

        commonDimensions = DefaultCommonDimensions(
            currentUser,
            VpnStateMonitor(),
            ServerListUpdaterPrefs(MockSharedPreferencesProvider()),
            FakeIsCredentialLessEnabled(true)
        )
        upgradeTelemetry = createUpgradeTelemetry()
    }

    // Each call simulates a new app process; experimentEnrollmentPrefs is shared, like persistent storage.
    private fun createUpgradeTelemetry(): UpgradeTelemetry {
        val helper = TelemetryFlowHelper(testScope.backgroundScope, DefaultTelemetryReporter(mockTelemetry))
        return UpgradeTelemetry(
            mainScope = testScope.backgroundScope,
            commonDimensions = commonDimensions,
            currentUser = currentUser,
            clock = { fakeTime },
            telemetryHelperLazy = { helper },
            isCredentiallessUpsellVerificationExperimentEnabled = experimentFF,
            installationId = { installationId },
            experimentEnrollmentPrefs = experimentEnrollmentPrefs,
            effectiveCurrentUserSettings = EffectiveCurrentUserSettings(testScope.backgroundScope, userSettingsFlow),
        )
    }

    @Test
    fun `upsell_display event dimensions`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(
            upgradeSource = UpgradeSource.COUNTRIES,
            upgradeTrigger = UpgradeTrigger.COUNTRY_SELECTION,
            reference = "ref",
        )

        val expectedDimensions = mapOf(
            "modal_source" to "countries",
            "modal_trigger" to "country_selection",
            "new_free_plan_ui" to "yes",
            "user_country" to "n/a",
            "vpn_status" to "off",
            "user_plan" to "free",
            "days_since_account_creation" to "0",
            "reference" to "ref",
            "is_credential_less_enabled" to "yes",
            "user_tier" to "free",
        )
        verify {
            mockTelemetry.event(UPSELL_GROUP, "upsell_display", emptyMap(), expectedDimensions)
        }
    }

    @Test
    fun `flow_type dimension`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(
            upgradeSource = UpgradeSource.COUNTRIES,
            upgradeTrigger = UpgradeTrigger.HOME_CAROUSEL,
            reference = "ref",
        )
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.ONE_CLICK, "plan", PaymentCycle.Year(1))

        verify {
            mockTelemetry.event(UPSELL_GROUP, "upsell_display", emptyMap(), any())
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_upgrade_attempt",
                emptyMap(),
                withArg {
                    assertEquals("one_click", it["flow_type"])
                    assertEquals("plan", it["upgraded_user_plan"])
                    assertEquals("12", it["billing_cycle"])
                }
            )
        }
    }

    @Test
    fun `modal_source and has_eligible_price are carried over to subsequent events`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onPricesLoaded(hasIntroPrices = true, timeToPrice = 2.seconds)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))

        verify {
            listOf(
                "upsell_display",
                "upsell_price_display",
                "upsell_upgrade_attempt",
                "upsell_success"
            ).forEach { event ->
                mockTelemetry.event(
                    UPSELL_GROUP,
                    event,
                    emptyMap(),
                    withArg { assertEquals("netshield", it["modal_source"]) }
                )
            }
            listOf("upsell_price_display", "upsell_upgrade_attempt", "upsell_success").forEach { event ->
                mockTelemetry.event(
                    UPSELL_GROUP,
                    event,
                    emptyMap(),
                    withArg { assertEquals("true", it["has_intro_price"]) }
                )
            }
        }
    }

    @Test
    fun `time_to_price is reported only with upsell_price_display`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onPricesLoaded(hasIntroPrices = false, timeToPrice = 2.seconds)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))

        verify {
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_price_display",
                emptyMap(),
                withArg { assertEquals("1-3s", it["time_to_price"]) }
            )
            listOf("upsell_upgrade_attempt", "upsell_success").forEach { event ->
                mockTelemetry.event(
                    UPSELL_GROUP,
                    event,
                    emptyMap(),
                    withArg { assertEquals(null, it["time_to_price"]) }
                )
            }
        }
    }

    @Test
    fun `upsell_price_not_displayed event dimensions`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onPricesNotDisplayed(PriceNotDisplayedReason.STORE_UNAVAILABLE, 305, 5.seconds)

        verify {
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_price_not_displayed",
                emptyMap(),
                withArg {
                    assertEquals("netshield", it["modal_source"])
                    assertEquals("store_unavailable", it["price_not_displayed_reason"])
                    assertEquals("305", it["error_code"])
                    assertEquals("3-10s", it["time_to_price"])
                }
            )
        }
    }

    @Test
    fun `error_code is n_a when there is no payments error code`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onPricesNotDisplayed(PriceNotDisplayedReason.CLOSED_EARLY, null, 500.milliseconds)

        verify {
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_price_not_displayed",
                emptyMap(),
                withArg {
                    assertEquals("closed_early", it["price_not_displayed_reason"])
                    assertEquals("n/a", it["error_code"])
                    assertEquals("<1s", it["time_to_price"])
                }
            )
        }
    }

    @Test
    fun `test time_to_price buckets`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        fun testCase(timeToPrice: Duration, expectedBucket: String) {
            val dimensionsSlot = slot<Map<String, String>>()
            every { mockTelemetry.event(any(), any(), any(), capture(dimensionsSlot)) } just runs
            upgradeTelemetry.onPricesLoaded(hasIntroPrices = false, timeToPrice = timeToPrice)
            assertEquals(expectedBucket, dimensionsSlot.captured["time_to_price"])
        }

        testCase(0.seconds, "<1s")
        testCase(1.seconds - 1.milliseconds, "<1s")
        testCase(1.seconds, "1-3s")
        testCase(3.seconds - 1.milliseconds, "1-3s")
        testCase(3.seconds, "3-10s")
        testCase(10.seconds - 1.milliseconds, "3-10s")
        testCase(10.seconds, ">10s")
        testCase(5.minutes, ">10s")
    }

    @Test
    fun `upsell_price_not_displayed more than 10 minutes after first event is ignored`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        fakeTime = 10.minutes.inWholeMilliseconds + 1
        upgradeTelemetry.onPricesNotDisplayed(PriceNotDisplayedReason.CLOSED_EARLY, null, 10.minutes)

        verify(exactly = 0) {
            mockTelemetry.event(UPSELL_GROUP, "upsell_price_not_displayed", any(), any())
        }
    }

    @Test
    fun `when new flow starts it overrides the previous modal_source`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.NETSHIELD, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.ADVANCED_CUSTOMIZATION, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES, null)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))

        verify {
            listOf("upsell_display", "upsell_upgrade_attempt", "upsell_success").forEach { event ->
                mockTelemetry.event(
                    UPSELL_GROUP,
                    event,
                    emptyMap(),
                    withArg { assertEquals("profiles", it["modal_source"]) }
                )
            }
        }
    }

    @Test
    fun `on success both old and new plan is reported`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.ADVANCED_CUSTOMIZATION, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.REGULAR, PaymentCycle.Year(1))

        verify {
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_success",
                emptyMap(),
                withArg {
                    assertEquals("free", it["user_plan"])
                    assertEquals("new_plan", it["upgraded_user_plan"])
                    assertEquals("12", it["billing_cycle"])
                }
            )
        }
    }

    @Test
    fun `external upgrade success reports n_a billing cycle`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.ADVANCED_CUSTOMIZATION, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.EXTERNAL, null)

        verify {
            mockTelemetry.event(
                UPSELL_GROUP,
                "upsell_success",
                emptyMap(),
                withArg {
                    assertEquals("external", it["flow_type"])
                    assertEquals("new_plan", it["upgraded_user_plan"])
                    assertEquals("n/a", it["billing_cycle"])
                }
            )
        }
    }

    @Test
    fun `test days_since_account_creation buckets`() = testScope.runTest {
        fun testCase(timeSinceCreation: Duration, expectedBucket: String, createdAtUtc: Long = 1) {
            testUserProvider.user = createAccountUser(createdAtUtc = createdAtUtc)
            fakeTime = createdAtUtc + timeSinceCreation.inWholeMilliseconds
            val dimensionsSlot = slot<Map<String, String>>() // Using slots allows for cleaner failure messages.
            every { mockTelemetry.event(any(), any(), any(), capture(dimensionsSlot)) } just runs
            upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.ADVANCED_CUSTOMIZATION, UpgradeTrigger.SETTINGS, null)
            assertEquals(expectedBucket, dimensionsSlot.captured["days_since_account_creation"])
        }

        testCase(createdAtUtc = 0, timeSinceCreation = 100.days, expectedBucket = "n/a") // Unknown creation date, rare.
        testCase(5.hours, "0")
        testCase(1.days, "1-3")
        testCase(3.days, "1-3")
        testCase(5.days, "4-7")
        testCase(8.days - 1.seconds, "4-7")
        testCase(8.days, "8-14")
        testCase(14.days + 1.seconds, "8-14")
        testCase(15.days - 1.seconds, "8-14")
        testCase(15.days, ">14")
        testCase(60.days, ">14")
    }

    @Test
    fun `upgrade more than 10 minutes after first event is ignored`() = testScope.runTest {
        upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.ADVANCED_CUSTOMIZATION, UpgradeTrigger.SETTINGS, null)
        upgradeTelemetry.onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
        fakeTime = 10.minutes.inWholeMilliseconds + 1
        upgradeTelemetry.onUpgradeSuccess("new_plan", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))

        verify(exactly = 0) {
            mockTelemetry.event(UPSELL_GROUP, "upsell_success", any(), any())
        }
    }

    @Test
    fun `GIVEN experiment enabled WHEN user is credentialless THEN experiment events are reported`() =
        testScope.runTest {
            testUserProvider.user = credentiallessUser
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            runFullUpgradeFlow()

            verify {
                val assertVariantB = variantAssert("b")
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), withArg(captureBlock = assertVariantB))
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = assertVariantB))
                }
            }
        }

    @Test
    fun `GIVEN experiment enabled WHEN prices are not displayed THEN experiment event is reported`() =
        testScope.runTest {
            testUserProvider.user = credentiallessUser
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
            upgradeTelemetry.onPricesNotDisplayed(PriceNotDisplayedReason.STORE_UNAVAILABLE, 305, 5.seconds)

            verify {
                mockTelemetry.event(
                    EXPERIMENT_GROUP,
                    "upsell_price_not_displayed",
                    any(),
                    withArg {
                        assertEquals("b", it["experiment_variant"])
                        assertEquals("store_unavailable", it["price_not_displayed_reason"])
                    }
                )
            }
        }

    @Test
    fun `GIVEN experiment enabled WHEN installation is in group A THEN variant a is reported`() =
        testScope.runTest {
            installationId = INSTALLATION_ID_A
            testUserProvider.user = credentiallessUser
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            upgradeTelemetry.onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)

            verify {
                val assertVariantA = variantAssert("a")
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), withArg(captureBlock = assertVariantA))
                mockTelemetry.event(EXPERIMENT_GROUP, "upsell_display", any(), withArg(captureBlock = assertVariantA))
            }
        }

    @Test
    fun `GIVEN experiment enabled WHEN user is a paid user THEN experiment events are reported`() =
        testScope.runTest {
            testUserProvider.set(TestUser.plusUser.vpnUser, createAccountUser(createdAtUtc = 100L, type = Type.Proton))
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            runFullUpgradeFlow()

            verify {
                val assertVariantB = variantAssert("b")
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), withArg(captureBlock = assertVariantB))
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = assertVariantB))
                }
            }
        }

    @Test
    fun `GIVEN experiment disabled WHEN user is credentialless THEN no experiment events are reported`() =
        testScope.runTest {
            testUserProvider.user = credentiallessUser
            upgradeTelemetry.start()

            runFullUpgradeFlow()

            verify(exactly = 0) { mockTelemetry.event(EXPERIMENT_GROUP, any(), any(), any()) }
        }

    @Test
    fun `GIVEN flow started as credentialless WHEN user creates account during flow THEN events stay in experiment`() =
        testScope.runTest {
            testUserProvider.user = credentiallessUser
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            with(upgradeTelemetry) {
                onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
                onPricesLoaded(hasIntroPrices = false, timeToPrice = 2.seconds)
                onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
                testUserProvider.set(
                    TestUser.plusUser.vpnUser.copy(userId = UserId("new id")),
                    createAccountUser(id = UserId("new id"), type = Type.Proton)
                )
                onUpgradeSuccess("vpn2022", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))
            }

            verify {
                val assertVariantB = variantAssert("b")
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = assertVariantB))
                }
            }
        }

    @Test
    fun `GIVEN flow started while enrolled WHEN feature flag is disabled during flow THEN events stay in experiment`() =
        testScope.runTest {
            testUserProvider.user = credentiallessUser
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            with(upgradeTelemetry) {
                onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
                onPricesLoaded(hasIntroPrices = false, timeToPrice = 2.seconds)
                experimentFF.setEnabled(false)
                onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
                onUpgradeSuccess("vpn2022", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))
            }

            verify {
                val assertVariantB = variantAssert("b")
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = assertVariantB))
                }
            }
        }

    @Test
    fun `GIVEN flow started while not enrolled WHEN experiment is enabled during flow THEN flow events are not in experiment`() =
        testScope.runTest {
            upgradeTelemetry.start()

            with(upgradeTelemetry) {
                onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
                experimentFF.setEnabled(true)
                onPricesLoaded(hasIntroPrices = false, timeToPrice = 2.seconds)
                onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
                onUpgradeSuccess("vpn2022", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))
            }

            verify(exactly = 1) {
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), any())
            }
            verify(exactly = 0) {
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), any())
                }
            }
        }

    @Test
    fun `GIVEN enrolled WHEN enrollment is lost and regained THEN experiment_enrolled is reported once`() =
        testScope.runTest {
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            experimentFF.setEnabled(false)
            experimentFF.setEnabled(true)
            runFullUpgradeFlow()

            verify(exactly = 1) {
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), withArg(captureBlock = variantAssert("b")))
            }
            verify {
                ALL_UPSELL_EVENTS.forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = variantAssert("b")))
                }
            }
        }

    @Test
    fun `GIVEN enrolled WHEN app is restarted THEN experiment_enrolled is not reported again`() =
        testScope.runTest {
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            val restartedUpgradeTelemetry = createUpgradeTelemetry()
            restartedUpgradeTelemetry.start()
            with(restartedUpgradeTelemetry) {
                onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
                onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
            }

            verify(exactly = 1) {
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), any())
            }
            verify {
                listOf("upsell_display", "upsell_upgrade_attempt").forEach { event ->
                    mockTelemetry.event(EXPERIMENT_GROUP, event, any(), withArg(captureBlock = variantAssert("b")))
                }
            }
        }

    @Test
    fun `GIVEN telemetry disabled WHEN enrolled THEN experiment_enrolled is reported once telemetry is enabled`() =
        testScope.runTest {
            userSettingsFlow.value = LocalUserSettings.Default.copy(telemetry = false)
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            verify(exactly = 0) { mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), any()) }

            userSettingsFlow.value = LocalUserSettings.Default.copy(telemetry = true)
            userSettingsFlow.value = LocalUserSettings.Default.copy(telemetry = false)
            userSettingsFlow.value = LocalUserSettings.Default.copy(telemetry = true)

            verify(exactly = 1) {
                mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), withArg(captureBlock = variantAssert("b")))
            }
        }

    @Test
    fun `GIVEN user logged out WHEN experiment enabled THEN experiment_enrolled is reported after login`() =
        testScope.runTest {
            testUserProvider.set(null, null)
            experimentFF.setEnabled(true)
            upgradeTelemetry.start()

            verify(exactly = 0) { mockTelemetry.event(EXPERIMENT_GROUP, "experiment_enrolled", any(), any()) }

            // Log in: the account user is available before the VPN user.
            testUserProvider.user = createAccountUser(createdAtUtc = 100L)
            testUserProvider.vpnUser = freeVpnUserAbControl

            verify(exactly = 1) {
                mockTelemetry.event(
                    EXPERIMENT_GROUP,
                    "experiment_enrolled",
                    any(),
                    withArg {
                        assertEquals("b", it["experiment_variant"])
                        assertEquals("free", it["user_plan"])
                        assertEquals("0", it["days_since_account_creation"])
                    }
                )
            }
        }

    private fun runFullUpgradeFlow() {
        with(upgradeTelemetry) {
            onUpgradeFlowStarted(UpgradeSource.PROFILES, UpgradeTrigger.PROFILES)
            onPricesLoaded(hasIntroPrices = false, timeToPrice = 2.seconds)
            onUpgradeAttempt(UpgradeFlowType.REGULAR, null, null)
            onUpgradeSuccess("vpn2022", UpgradeFlowType.REGULAR, PaymentCycle.Month(1))
        }
    }

    private fun variantAssert(expectedVariant: String): MockKAssertScope.(Map<String, String>) -> Unit =
        { assertEquals(expectedVariant, it["experiment_variant"]) }

    private val credentiallessUser = createAccountUser(createdAtUtc = 100L, type = Type.CredentialLess)

    companion object {
        private const val UPSELL_GROUP = "vpn.any.upsell"
        private const val EXPERIMENT_GROUP = "vpn.any.experiment_credentialless_upsell_verification_202611"
        // Variants for EXPERIMENT_GROUP, see assignExperimentVariant.
        private const val INSTALLATION_ID_A = "3f2b8c1e-7a4d-4e9b-8c2f-1d5a6b7c8e90"
        private const val INSTALLATION_ID_B = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d"
        private val ALL_UPSELL_EVENTS =
            listOf("upsell_display", "upsell_price_display", "upsell_upgrade_attempt", "upsell_success")
    }
}
