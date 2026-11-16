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

package com.protonvpn.android.telemetry

import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.di.InstallationId
import com.protonvpn.android.di.WallClock
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.settings.data.EffectiveCurrentUserSettings
import com.protonvpn.android.telemetry.CommonDimensions.Companion.NO_VALUE
import com.protonvpn.android.telemetry.experiments.ExperimentEnrollmentPrefs
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import com.protonvpn.android.ui.planupgrade.UpgradeFlowType
import com.protonvpn.android.utils.flatMapLatestNotNull
import com.protonvpn.android.utils.getValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

enum class UpgradeSource {
    ACCOUNT,
    ADVANCED_CUSTOMIZATION,
    ALLOW_LAN,
    CHANGE_SERVER,
    COUNTRIES,
    CUSTOM_DNS,
    DEFAULT_CONNECTION,
    DEVICES,
    DOWNGRADE,
    EXCLUDE_LOCATIONS,
    MODERATE_NAT,
    NETSHIELD,
    ONBOARDING,
    P2P,
    TOR,
    PROFILES,
    SECURE_CORE,
    SPLIT_TUNNELING,
    STREAMING,
    STREAMING_ACTIVITY,
    VPN_ACCELERATOR,
    PROMO_OFFER;

    val reportedName = name.lowercase()
}

enum class UpgradeTrigger {
    COUNTRIES_BANNER,
    COUNTRY_SELECTION,
    ERROR_DIALOG,
    HOME,
    HOME_BANNER,
    HOME_CAROUSEL,
    NETWORK_RESTRICTION,
    ONBOARDING,
    PROFILES,
    PROMO_OFFER_BANNER,
    PROMO_OFFER_POPUP,
    SEARCH,
    SEARCH_SELECTION,
    SETTINGS;

    val reportedName = name.lowercase()
}

enum class PriceNotDisplayedReason {
    PURCHASES_DISABLED,
    STORE_UNAVAILABLE,
    STORE_ERROR,
    NETWORK_ERROR,
    PAYMENTS_ERROR,
    MISSING_PRICES,
    OTHER_ERROR,
    CLOSED_EARLY;

    val reportedName = name.lowercase()
}

enum class AbTestCredentiallessUpsellVerification(val reportedValue: String) {
    A("a"), B("b");

    companion object {
        fun fromInstallationId(installationId: String) =
            if (installationId.hashCode() % 2 == 0) A else B
    }
}

@Singleton
class UpgradeTelemetry @Inject constructor(
    private val mainScope: CoroutineScope,
    private val commonDimensions: CommonDimensions,
    private val currentUser: CurrentUser,
    @param:WallClock private val clock: () -> Long,
    telemetryHelperLazy: dagger.Lazy<TelemetryFlowHelper>,
    private val isCredentiallessUpsellVerificationExperimentEnabled:
        IsCredentiallessUpsellVerificationExperimentEnabled,
    @param:InstallationId private val installationId: () -> String,
    private val experimentEnrollmentPrefs: ExperimentEnrollmentPrefs,
    private val effectiveCurrentUserSettings: EffectiveCurrentUserSettings,
) {
    private val helper by telemetryHelperLazy

    private var currentUpgradeFlow: UpgradeFlow? = null
    private val validUpgradeFlow: UpgradeFlow? get() = currentUpgradeFlow?.takeIf { it.timestamp + UPGRADE_FLOW_VALID_MS >= clock() }

    // Group of the enrolled installation, null when not enrolled. It's only used to decide whether a new upgrade
    // flow belongs to the experiment. Once a flow starts, its events are reported with the flow's group even if
    // enrollment changes (e.g. credentialless user creates an account during the upgrade flow).
    private var enrolledExperimentGroup: AbTestCredentiallessUpsellVerification? = null

    fun start() {
        // Telemetry drops events while it's disabled, so record enrollment as reported only when the event
        // can actually be sent. If telemetry is enabled later, enrollment is reported then.
        // Enrollment is reported only for a logged in user, so that it always has the user dimensions.
        currentUser.vpnUserFlow
            .flatMapLatestNotNull {
                combine(
                    isCredentiallessUpsellVerificationExperimentEnabled.observe(),
                    effectiveCurrentUserSettings.telemetry,
                ) { isEnabled, isTelemetryEnabled ->
                    isEnabled && isTelemetryEnabled
                }
            }
            .distinctUntilChanged()
            .onEach { isEnrolled ->
                if (isEnrolled) {
                    onExperimentEnrolled()
                } else {
                    resetExperimentEnrollment()
                }
            }
            .launchIn(mainScope)
    }

    private fun onExperimentEnrolled() {
        helper.runSerially {
            if (enrolledExperimentGroup != null) return@runSerially
            val measurementGroup = EXPERIMENT_CREDENTIALLESS_UPSELL_VERIFICATION_MEASUREMENT_GROUP
            val experimentGroup = AbTestCredentiallessUpsellVerification.fromInstallationId(installationId())
            enrolledExperimentGroup = experimentGroup

            // Report enrollment once per installation, not on every app start.
            if (experimentEnrollmentPrefs.markEnrolled(measurementGroup)) {
                eventExperiment("experiment_enrolled", createBasicUpsellDimensions(), experimentGroup)
            }
        }
    }

    private fun resetExperimentEnrollment() {
        helper.runSerially {
            enrolledExperimentGroup = null
        }
    }

    fun onUpgradeFlowStarted(
        upgradeSource: UpgradeSource,
        upgradeTrigger: UpgradeTrigger,
        countryId: CountryId? = null,
        reference: String? = null
    ) {
        helper.runSerially {
            val dimensions = createDimensions(
                upgradeSource,
                upgradeTrigger,
                countryId,
                reference,
            )
            val flow = UpgradeFlow(dimensions, enrolledExperimentGroup, clock())
            currentUpgradeFlow = flow
            reportEvent("upsell_display", dimensions, flow)
        }
    }

    fun onPricesLoaded(hasIntroPrices: Boolean, timeToPrice: Duration) {
        helper.runSerially {
            currentUpgradeFlow?.update { it + Pair("has_intro_price", hasIntroPrices.toTelemetry()) }
            validUpgradeFlow?.let { upgrade ->
                val dimensions = upgrade.dimensions + (KEY_TIME_TO_PRICE to timeToPriceBucket(timeToPrice))
                reportEvent("upsell_price_display", dimensions, upgrade)
            }
        }
    }

    // Report that the user left the upsell screen without seeing prices.
    fun onPricesNotDisplayed(reason: PriceNotDisplayedReason, errorCode: Int?, timeToPrice: Duration) {
        helper.runSerially {
            validUpgradeFlow?.let { upgrade ->
                val dimensions = upgrade.dimensions + mapOf(
                    "price_not_displayed_reason" to reason.reportedName,
                    "error_code" to (errorCode?.toString() ?: NO_VALUE),
                    KEY_TIME_TO_PRICE to timeToPriceBucket(timeToPrice),
                )
                reportEvent("upsell_price_not_displayed", dimensions, upgrade)
            }
        }
    }

    fun onUpgradeAttempt(flowType: UpgradeFlowType, planId: String?, paymentCycle: PaymentCycle?) {
        helper.runSerially {
            validUpgradeFlow?.let { upgrade ->
                val dimensions = upgrade.dimensions + buildMap {
                    put("upgraded_user_plan", planId ?: NO_VALUE)
                    put("billing_cycle", paymentCycle.toTelemetryBillingCycleMonths() ?: NO_VALUE)
                }
                reportEvent("upsell_upgrade_attempt", dimensions.withFlowType(flowType), upgrade)
            }
        }
    }

    fun onUpgradeSuccess(newPlanId: String?, flowType: UpgradeFlowType, paymentCycle: PaymentCycle?) {
        helper.runSerially {
            validUpgradeFlow?.let { upgrade ->
                val upgradedPlan = newPlanId ?: NO_VALUE
                val dimensions = upgrade.dimensions + mapOf(
                    "upgraded_user_plan" to upgradedPlan,
                    "billing_cycle" to (paymentCycle.toTelemetryBillingCycleMonths() ?: NO_VALUE),
                )
                currentUpgradeFlow = null
                reportEvent("upsell_success", dimensions.withFlowType(flowType), upgrade)
            }
        }
    }

    private fun TelemetryFlowHelper.RunSeriallyScope.reportEvent(
        eventName: String,
        dimensions: Map<String, String>,
        upgrade: UpgradeFlow,
    ) {
        event(measurementGroup = MEASUREMENT_GROUP, event = eventName, dimensions = dimensions)
        if (upgrade.experimentGroupCredlessUpsell != null) {
            eventExperiment(eventName, dimensions, upgrade.experimentGroupCredlessUpsell)
        }
    }

    private fun TelemetryFlowHelper.RunSeriallyScope.eventExperiment(
        eventName: String,
        dimensions: Map<String, String>,
        experimentGroup: AbTestCredentiallessUpsellVerification,
    ) {
        event(
            measurementGroup = EXPERIMENT_CREDENTIALLESS_UPSELL_VERIFICATION_MEASUREMENT_GROUP,
            event = eventName,
            dimensions = dimensions + ("experiment_variant" to experimentGroup.reportedValue)
        )
    }

    private suspend fun createDimensions(
        upgradeSource: UpgradeSource,
        upgradeTrigger: UpgradeTrigger,
        countryId: CountryId?,
        reference: String?,
    ): Map<String, String> =
        createBasicUpsellDimensions() + buildMap {
            put("modal_source", upgradeSource.reportedName)
            put("modal_trigger", upgradeTrigger.reportedName)
            put("new_free_plan_ui", "yes") // Used to be a feature flag.
            put("reference", reference ?: NO_VALUE)

            if (countryId != null && !countryId.isFastest) {
                put("country", countryId.countryCode)
            }
        }

    private suspend fun createBasicUpsellDimensions(): Map<String, String> = buildMap {
        val user = currentUser.user()
        val vpnUser = currentUser.vpnUser()

        commonDimensions.add(
            this,
            CommonDimensions.Key.USER_COUNTRY_LEGACY,
            CommonDimensions.Key.VPN_STATUS_LEGACY,
            CommonDimensions.Key.USER_TIER_LEGACY,
            CommonDimensions.Key.IS_CREDENTIAL_LESS_ENABLED_LEGACY
        )
        if (user != null && vpnUser != null) {
            val timeSinceCreation = (clock() - user.createdAtUtc).milliseconds.takeIf { user.createdAtUtc > 0 }
            put("days_since_account_creation", accountCreationBucket(timeSinceCreation))
            put("user_plan", vpnUser.planName ?: NO_VALUE)
        }
    }

    private fun Map<String, String>.withFlowType(flowType: UpgradeFlowType) =
        this + ("flow_type" to flowType.toStatsName())

    private fun accountCreationBucket(timeSinceCreation: Duration?): String {
        if (timeSinceCreation == null) return NO_VALUE

        val days = timeSinceCreation.inWholeDays
        return when {
            days == 0L -> "0"
            days <= 3 -> "1-3"
            days <= 7 -> "4-7"
            days <= 14 -> "8-14"
            else -> ">14"
        }
    }

    private fun timeToPriceBucket(timeToPrice: Duration): String = when {
        timeToPrice < 1.seconds -> "<1s"
        timeToPrice < 3.seconds -> "1-3s"
        timeToPrice < 10.seconds -> "3-10s"
        else -> ">10s"
    }

    private class UpgradeFlow(
        private var dimensionsMap: Map<String, String>,
        val experimentGroupCredlessUpsell: AbTestCredentiallessUpsellVerification?,
        val timestamp: Long,
    ) {
        val dimensions get() = dimensionsMap

        fun update(transform: (Map<String, String>) -> Map<String, String>) {
            dimensionsMap = transform(dimensionsMap)
        }
    }

    companion object {
        private const val MEASUREMENT_GROUP = "vpn.any.upsell"
        private const val KEY_TIME_TO_PRICE = "time_to_price"
        private const val EXPERIMENT_CREDENTIALLESS_UPSELL_VERIFICATION_MEASUREMENT_GROUP =
            "vpn.any.experiment_credentialless_upsell_verification_202611"
        private val UPGRADE_FLOW_VALID_MS = TimeUnit.MINUTES.toMillis(10)
    }
}
