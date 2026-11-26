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

package com.protonvpn.android.ui.planupgrade.comparison_table

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.ProtonVpnPreview
import com.protonvpn.android.base.ui.SimpleTopAppBar
import com.protonvpn.android.base.ui.TopAppBarCloseIcon
import com.protonvpn.android.base.ui.VpnTextButton
import com.protonvpn.android.base.ui.copy
import com.protonvpn.android.base.ui.largeScreenContentPadding
import com.protonvpn.android.base.ui.theme.VpnTheme
import com.protonvpn.android.base.ui.theme.enableEdgeToEdgeVpn
import com.protonvpn.android.promooffers.data.ApiNotificationTypes
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.redesign.base.ui.ProtonSnackbar
import com.protonvpn.android.redesign.base.ui.ProtonSnackbarType
import com.protonvpn.android.redesign.base.ui.showSnackbar
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.telemetry.onboarding.OnboardingTelemetry
import com.protonvpn.android.ui.planupgrade.PaymentPanel
import com.protonvpn.android.ui.planupgrade.PaymentPanelState
import com.protonvpn.android.ui.planupgrade.UpgradeActivityHelper
import com.protonvpn.android.ui.planupgrade.UpgradeDialogLauncherVM
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.getPaymentErrorString
import com.protonvpn.android.ui.planupgrade.plusPlanDisplayName
import com.protonvpn.android.utils.Constants
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import me.proton.core.compose.component.VerticalSpacer
import javax.inject.Inject

/**
 * Upgrade activity with a plan comparison table.
 */
@AndroidEntryPoint
class UpgradeDialogActivity : AppCompatActivity() {

    private val viewModel by viewModels<UpgradeDialogViewModel>()
    private val upsellBenefitsViewModel by viewModels<UpsellBenefitsViewModel>()

    @Inject lateinit var onboardingTelemetry: dagger.Lazy<OnboardingTelemetry>

    private val upgradeActivityHelper = UpgradeActivityHelper(this, ::afterPaymentSuccess)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeVpn()

        val plusCountries = upsellBenefitsViewModel.getAllCountryCount()
        val (upgradeSource, upgradeTrigger, country) = UpgradeDialogLauncherVM.getUpgradeSourceInfo(intent)
        val initialPlusBenefits = upgradeSource?.let { plusBenefitsFor(upgradeSource, country, plusCountries) }
        if (initialPlusBenefits == null || upgradeTrigger == null) {
            Toast.makeText(this, R.string.something_went_wrong, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val plusBenefits = mutableStateOf(initialPlusBenefits)
        upgradeActivityHelper.onCreate(viewModel)

        lifecycleScope.launch {
            when(val current = plusBenefits.value) {
                is PlusBenefits.Countries ->
                    plusBenefits.value = current.copy(freeCountries = upsellBenefitsViewModel.getFreeCountryCount())
                is PlusBenefits.Devices ->
                    plusBenefits.value = current.copy(freeCountries = upsellBenefitsViewModel.getFreeCountryCount())
                is PlusBenefits.SplitTunneling ->
                    plusBenefits.value = current.copy(freeCountries = upsellBenefitsViewModel.getFreeCountryCount())

                else -> Unit
            }
        }
        viewModel.loadBuiltinUpsellPlans(
            notificationType =
                if (upgradeSource == UpgradeSource.ONBOARDING) ApiNotificationTypes.TYPE_BUILTIN_UPSELL_ONBOARDING
                else ApiNotificationTypes.TYPE_BUILTIN_UPSELL_PADLOCK,
            supportedPlanNames =
                if (upgradeSource == UpgradeSource.ONBOARDING) listOf(Constants.CURRENT_PLUS_PLAN)
                else listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN),
            // Even onboarding can show Unlimited if it's specified by notification.
            campaignPlanNames = listOf(Constants.CURRENT_PLUS_PLAN, Constants.CURRENT_BUNDLE_PLAN),
            shouldReportTelemetry = savedInstanceState == null,
            upgradeSource = upgradeSource,
            upgradeTrigger = upgradeTrigger,
            countryId = country,
        )
        val snackbarHostState = SnackbarHostState()
        viewModel.eventErrorMessage.receiveAsFlow()
            .flowWithLifecycle(lifecycle)
            .onEach { error ->
                val snackbarString = error.getPaymentErrorString(this)
                snackbarHostState.showSnackbar(snackbarString, type = ProtonSnackbarType.ERROR)
            }
            .launchIn(lifecycleScope)
        setContent {
            VpnTheme {
                PlanUpgradeDialog(
                    plusBenefits = plusBenefits.value,
                    showNotNowButton = upgradeSource == UpgradeSource.ONBOARDING,
                    paymentPanelState = viewModel.fullPanelState.collectAsStateWithLifecycle().value,
                    snackbarHostState = snackbarHostState,
                    onClose = ::finish,
                    modifier = Modifier
                        .fillMaxSize()
                )
            }
        }
    }

    private fun afterPaymentSuccess(successPaymentState: UpgradeDialogViewModel.State.PurchaseSuccess) {
        onboardingTelemetry.get().onOnboardingPaymentSuccess(
            newPlanName = successPaymentState.newPlanName,
            paymentCycle = successPaymentState.paymentCycle,
        )
    }

    companion object {
        private fun plusBenefitsFor(
            upgradeSource: UpgradeSource,
            country: CountryId?,
            plusCountries: Int,
        ): PlusBenefits? = when (upgradeSource) {
            UpgradeSource.ADVANCED_CUSTOMIZATION,
            UpgradeSource.ALLOW_LAN,
            UpgradeSource.CUSTOM_DNS,
            UpgradeSource.DEFAULT_CONNECTION,
            UpgradeSource.EXCLUDE_LOCATIONS,
            UpgradeSource.MODERATE_NAT -> PlusBenefits.AdvancedCustomization

            UpgradeSource.ACCOUNT,
            UpgradeSource.CHANGE_SERVER,
            UpgradeSource.DOWNGRADE,
            UpgradeSource.COUNTRIES -> PlusBenefits.Countries(
                country = country,
                freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
                plusCountriesRounded = plusCountries.roundToTens(),
            )
            UpgradeSource.DEVICES -> PlusBenefits.Devices(
                freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
                plusCountriesRounded = plusCountries.roundToTens(),
            )
            UpgradeSource.NETSHIELD -> PlusBenefits.NetShield
            UpgradeSource.ONBOARDING -> PlusBenefits.Onboarding(
                freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
                plusCountriesRounded = plusCountries.roundToTens(),
            )
            UpgradeSource.P2P -> PlusBenefits.P2p
            UpgradeSource.PROFILES -> PlusBenefits.Profiles
            UpgradeSource.SECURE_CORE -> PlusBenefits.SecureCore
            UpgradeSource.SPLIT_TUNNELING -> PlusBenefits.SplitTunneling(
                freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
                plusCountriesRounded = plusCountries.roundToTens(),
            )
            UpgradeSource.STREAMING -> PlusBenefits.Streaming
            UpgradeSource.STREAMING_ACTIVITY -> PlusBenefits.StreamingBlocked
            UpgradeSource.TOR -> PlusBenefits.Tor
            UpgradeSource.VPN_ACCELERATOR -> PlusBenefits.Speed

            UpgradeSource.PROMO_OFFER -> {
                throw IllegalArgumentException("Notifications don't open UpgradeDialogActivity.")
            }
        }
    }
}

@VisibleForTesting
@Composable
fun PlanUpgradeDialog(
    plusBenefits: PlusBenefits,
    paymentPanelState: PaymentPanelState,
    snackbarHostState: SnackbarHostState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.systemBars,
    showNotNowButton: Boolean = false,
    pagerState: PagerState = rememberPagerState { paymentPanelState.displayedPlans.plans.size },
) {
    val (plans, selectedPlanIndex) = paymentPanelState.displayedPlans
    // While plans are loading the Plus page is displayed.
    val gradients = plans
        .map { if (it.isUnlimited) UpsellGradient.unlimited else UpsellGradient.plus }
        .ifEmpty { listOf(UpsellGradient.plus) }
    Scaffold(
        topBar = {
            if (!showNotNowButton) {
                SimpleTopAppBar(
                    title = {},
                    navigationIcon = { TopAppBarCloseIcon(onClose) },
                    backgroundColor = Color.Transparent,
                )
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .largeScreenContentPadding()
                    .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            ) {
                PaymentPanel(
                    viewState = paymentPanelState,
                    onClose = onClose,
                    planPagerPosition = pagerState::pagePosition,
                    modifier = Modifier
                )
                if (showNotNowButton) {
                    VerticalSpacer(height = 8.dp)
                    VpnTextButton(
                        text = stringResource(R.string.upgrade_not_now_button),
                        onClick = onClose
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                snackbar = { snackbarData ->
                    ProtonSnackbar(snackbarData = snackbarData)
                },
            )
        },
        contentWindowInsets = WindowInsets(0,0,0,0),
        modifier = modifier
            .upsellBackground(gradients, pagerState::pagePosition),
        containerColor = Color.Transparent,
    ) { paddingValues ->
        UpsellPlanPager(
            pagerState = pagerState,
            plans = plans,
            selectedPlanIndex = selectedPlanIndex,
            onPlanSelected = paymentPanelState.onPlanSelected,
            userScrollEnabled = paymentPanelState.canSelectPlan,
            modifier = Modifier
                .fillMaxHeight()
                // Ignore the top padding, it'll be applied by consuming window insets be the
                // content.
                .padding(paddingValues.copy(top = 0.dp))
        ) { plan ->
            val pageModifier = Modifier.fillMaxSize()
            if (plan?.isUnlimited == true) {
                UpsellUnlimitedPage(
                    unlimitedPlanName = plan.displayName,
                    plusPlanName = plans.plusPlanDisplayName(),
                    windowInsets = windowInsets,
                    modifier = pageModifier,
                )
            } else {
                UpsellPlusPage(plusBenefits, windowInsets = windowInsets, modifier = pageModifier)
            }
        }
    }
}

internal fun Int.roundToTens() = (this / 10) * 10

@VisibleForTesting
class PlusBenefitsProvider : PreviewParameterProvider<PlusBenefits> {
    override val values: Sequence<PlusBenefits> = sequenceOf(
        PlusBenefits.AdvancedCustomization,
        PlusBenefits.Countries(
            country = CountryId.sweden,
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = Constants.FALLBACK_COUNTRY_COUNT.roundToTens(),
        ),
        PlusBenefits.Countries(
            country = null,
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = Constants.FALLBACK_COUNTRY_COUNT.roundToTens(),
        ),
        PlusBenefits.Devices(
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = Constants.FALLBACK_COUNTRY_COUNT.roundToTens(),
        ),
        PlusBenefits.NetShield,
        PlusBenefits.Onboarding(
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = Constants.FALLBACK_COUNTRY_COUNT.roundToTens(),
        ),
        PlusBenefits.P2p,
        PlusBenefits.Profiles,
        PlusBenefits.SecureCore,
        PlusBenefits.Speed,
        PlusBenefits.Streaming,
        PlusBenefits.Tor,
    )

    override fun getDisplayName(index: Int): String {
        return values.toList()[index].javaClass.simpleName
    }
}

@ProtonVpnPreview
@Composable
private fun PreviewPlanUpgradeDialog(
    @PreviewParameter(PlusBenefitsProvider::class) plusBenefits: PlusBenefits
) {
    ProtonVpnPreview {
        val paymentPanelState = PaymentPanelState(
            upgradeState = UpgradeDialogViewModel.State.LoadingPlans(2),
            selectedCycle = null,
            {}, {}, {},
        )
        PlanUpgradeDialog(
            plusBenefits,
            paymentPanelState,
            SnackbarHostState(),
            onClose = {},
            modifier = Modifier.fillMaxSize(),
            showNotNowButton = plusBenefits is PlusBenefits.Onboarding,
        )
    }
}
