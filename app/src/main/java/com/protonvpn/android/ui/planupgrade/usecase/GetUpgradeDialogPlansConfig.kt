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

package com.protonvpn.android.ui.planupgrade.usecase

import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.LogLevel
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.promooffers.data.ApiNotification
import com.protonvpn.android.promooffers.data.ApiNotificationManager
import com.protonvpn.android.promooffers.data.ApiNotificationTypes
import com.protonvpn.android.promooffers.ui.NotificationIapParams
import com.protonvpn.android.promooffers.usecase.EnsureIapOfferStillValid
import com.protonvpn.android.ui.planupgrade.IapConstants
import com.protonvpn.android.ui.planupgrade.IsInAppUpgradeAllowedUseCase
import com.protonvpn.android.ui.planupgrade.PaymentCycle
import dagger.Reusable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

data class UpgradeDialogLoadPlansConfig(
    val planSelection: LoadPlansConfig,
    val preselectedCycle: PaymentCycle?,
    val showDiscountBadge: Boolean,
    val notificationReference: String?,
    val notificationId: String? = null,
    /**
     * Preselect the first plan that has a discounted offer instead of the first plan.
     * Set for campaigns whose discount may be available only for some of the plans.
     */
    val preselectDiscountedPlan: Boolean = false,
)

@Reusable
class GetUpgradeDialogPlansConfig(
    private val isInAppUpgradeAllowed: suspend () -> Boolean,
    private val activeNonOnboardingNotificationsFlow: Flow<List<ApiNotification>>,
    private val activeOnboardingNotificationsFlow: Flow<List<ApiNotification>>,
    private val awaitNotificationsUpdate: suspend () -> Unit,
    private val isOfferEligible: suspend (LoadPlansConfig) -> Boolean,
) {

    @Inject constructor(
        isInAppUpgradeAllowedUseCase: IsInAppUpgradeAllowedUseCase,
        notificationsManager: ApiNotificationManager,
        ensureIapOfferStillValid: EnsureIapOfferStillValid,
    ) : this(
        isInAppUpgradeAllowed = isInAppUpgradeAllowedUseCase::invoke,
        activeNonOnboardingNotificationsFlow = notificationsManager.activeNonOnboardingNotificationsFlow,
        activeOnboardingNotificationsFlow = notificationsManager.activeOnboardingNotificationsFlow,
        awaitNotificationsUpdate = notificationsManager::awaitUpdateFinish,
        isOfferEligible = ensureIapOfferStillValid::invoke,
    )

    // Check this before fetching the config. The config functions don't check it.
    suspend fun isUpgradeAllowed(): Boolean = isInAppUpgradeAllowed()

    /**
     * Config for built-in upsells (paywall, padlocks).
     * An active notification's offers are loaded the same way as for banners and pop-ups: only plans and offers
     * matching the notification are included in the dialog.
     * If the user is not eligible to any offer for the notification, then default builtin configuration is used
     * (rather than displaying error).
     */
    suspend fun forBuiltinUpsell(
        notificationType: Int,
        supportedDefaultPlanNames: List<String>,
        supportedCampaignPlanNames: List<String> = supportedDefaultPlanNames,
    ): UpgradeDialogLoadPlansConfig {
        val notification = withTimeoutOrNull(5.seconds) {
            // Note: this relies on ApiNotificationManager starting the first update
            // before onboarding view model calls this function.
            // ApiNotificationManager starts update on login event which is before the onboarding
            // screen can load. But it's fragile.
            awaitNotificationsUpdate()
            val notifications = if (notificationType == ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING) {
                activeOnboardingNotificationsFlow
            } else {
                activeNonOnboardingNotificationsFlow
            }
            notifications
                .first()
                .firstOrNull { it.type == notificationType }
        }
        return notification
            ?.let { campaignConfig(notificationType, it, supportedCampaignPlanNames) }
            ?: defaultConfig(supportedDefaultPlanNames)
    }

    /** The notification's offers, or null when it has none or the user isn't eligible for any of them. */
    private suspend fun campaignConfig(
        notificationType: Int,
        notification: ApiNotification,
        planNames: List<String>,
    ): UpgradeDialogLoadPlansConfig? {
        val iapParams = notification.offer?.panel?.iapProductDetails?.google
        if (iapParams == null || (iapParams.offerTag == null && iapParams.baseOfferTag == null)) return null
        val planSelection = LoadPlansConfig.WithOfferTag(
            discountOfferTag = iapParams.offerTag,
            baseOfferTag = iapParams.baseOfferTag,
            planNames = planNames,
        )
        if (!isOfferEligible(planSelection)) {
            ProtonLogger.logCustom(
                LogLevel.DEBUG,
                LogCategory.PROMO,
                "Not eligible for type $notificationType notification ${notification.id}, using the default offer"
            )
            return null
        }
        return UpgradeDialogLoadPlansConfig(
            planSelection = planSelection,
            preselectedCycle = iapParams.preselectedCycle,
            showDiscountBadge = false,
            notificationReference = notification.reference,
            notificationId = notification.id,
            preselectDiscountedPlan = iapParams.offerTag != null,
        )
    }

    private fun defaultConfig(planNames: List<String>) = UpgradeDialogLoadPlansConfig(
        planSelection = LoadPlansConfig.WithOptionalDiscount(
            planNames = planNames,
            paymentCycles = IapConstants.DEFAULT_PAYMENT_CYCLES,
            discountOfferTags = listOf(IapConstants.INTRO_PRICE),
        ),
        preselectedCycle = PaymentCycle.Year(1),
        showDiscountBadge = true,
        notificationReference = null,
    )

    suspend fun forNotification(
        iapParams: NotificationIapParams,
        notificationReference: String?,
    ): UpgradeDialogLoadPlansConfig {
        return UpgradeDialogLoadPlansConfig(
            planSelection = iapParams.loadPlansConfig,
            preselectedCycle = iapParams.preselectedCycle,
            showDiscountBadge = false,
            notificationReference = notificationReference,
        )
    }
}
