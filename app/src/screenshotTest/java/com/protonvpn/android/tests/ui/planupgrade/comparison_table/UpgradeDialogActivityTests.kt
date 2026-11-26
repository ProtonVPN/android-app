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

package com.protonvpn.android.tests.ui.planupgrade.comparison_table

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.android.tools.screenshot.PreviewTest
import com.protonvpn.android.annotations.ProtonVpnTestPreview
import com.protonvpn.android.base.ui.ProtonVpnPreview
import com.protonvpn.android.redesign.CountryId
import com.protonvpn.android.ui.planupgrade.PaymentPanelState
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.comparison_table.PlanUpgradeDialog
import com.protonvpn.android.ui.planupgrade.comparison_table.UpgradeDialogActivity.BenefitsViewState
import com.protonvpn.android.utils.Constants

// One function per state instead of @PreviewParameter: reference image names then don't depend on a provider class
// or the order of its values.

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogAdvancedCustomization() {
    UpgradeDialogScreenshot(BenefitsViewState.AdvancedCustomization)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogCountriesWithCountry() {
    UpgradeDialogScreenshot(
        BenefitsViewState.Countries(
            country = CountryId.sweden,
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = PLUS_COUNTRIES_ROUNDED,
        )
    )
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogCountries() {
    UpgradeDialogScreenshot(
        BenefitsViewState.Countries(
            country = null,
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = PLUS_COUNTRIES_ROUNDED,
        )
    )
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogDevices() {
    UpgradeDialogScreenshot(
        BenefitsViewState.Devices(
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = PLUS_COUNTRIES_ROUNDED,
        )
    )
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogNetShield() {
    UpgradeDialogScreenshot(BenefitsViewState.NetShield)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogOnboarding() {
    UpgradeDialogScreenshot(
        BenefitsViewState.Onboarding(
            freeCountries = Constants.FALLBACK_FREE_COUNTRY_COUNT,
            plusCountriesRounded = PLUS_COUNTRIES_ROUNDED,
        )
    )
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogP2p() {
    UpgradeDialogScreenshot(BenefitsViewState.P2p)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogProfiles() {
    UpgradeDialogScreenshot(BenefitsViewState.Profiles)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogSecureCore() {
    UpgradeDialogScreenshot(BenefitsViewState.SecureCore)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogSpeed() {
    UpgradeDialogScreenshot(BenefitsViewState.Speed)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogStreaming() {
    UpgradeDialogScreenshot(BenefitsViewState.Streaming)
}

@PreviewTest
@ProtonVpnTestPreview
@Composable
fun UpgradeDialogTor() {
    UpgradeDialogScreenshot(BenefitsViewState.Tor)
}

private const val PLUS_COUNTRIES_ROUNDED = (Constants.FALLBACK_COUNTRY_COUNT / 10) * 10

@Composable
private fun UpgradeDialogScreenshot(state: BenefitsViewState) {
    ProtonVpnPreview {
        val paymentPanelState = PaymentPanelState(
            upgradeState = UpgradeDialogViewModel.State.LoadingPlans(2, null),
            selectedCycle = null,
            { _ -> }, {}, {},
        )
        PlanUpgradeDialog(
            state,
            paymentPanelState,
            SnackbarHostState(),
            {},
            Modifier.fillMaxSize()
        )
    }
}
