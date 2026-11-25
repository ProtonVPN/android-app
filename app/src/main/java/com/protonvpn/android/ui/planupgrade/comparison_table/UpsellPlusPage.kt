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

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.protonvpn.android.base.ui.upsellGradientStart
import com.protonvpn.android.redesign.CountryId
import me.proton.core.compose.theme.ProtonTheme

/**
 * Selects the VPN Plus comparison table displayed on the Plus page of the upgrade screen.
 */
sealed class PlusBenefits {
    object AdvancedCustomization : PlusBenefits()
    data class Countries(
        val country: CountryId?,
        val freeCountries: Int,
        val plusCountriesRounded: Int,
    ) : PlusBenefits()
    data class Devices(
        val freeCountries: Int,
        val plusCountriesRounded: Int,
    ) : PlusBenefits()
    object NetShield : PlusBenefits()
    data class Onboarding(
        val freeCountries: Int,
        val plusCountriesRounded: Int,
    ) : PlusBenefits()
    object P2p : PlusBenefits()
    object Profiles : PlusBenefits()
    object SecureCore : PlusBenefits()
    object Speed : PlusBenefits()
    data class SplitTunneling(
        val freeCountries: Int,
        val plusCountriesRounded: Int,
    ) : PlusBenefits()
    object Streaming : PlusBenefits()
    object StreamingBlocked : PlusBenefits()
    object Tor : PlusBenefits()
}

@Composable
fun UpsellPlusPage(
    plusBenefits: PlusBenefits,
    windowInsets: WindowInsets,
    modifier: Modifier = Modifier.Companion,
) {
    UpsellScrollablePage(
        topFadeColor = ProtonTheme.colors.upsellGradientStart,
        windowInsets = windowInsets,
        modifier = modifier,
    ) { tableModifier ->

        // Note: UpgradeSource to panel type is not an ideal mapping, but it makes it easy to
        // combine old and new dialogs during the experiments.
        when (plusBenefits) {
            PlusBenefits.AdvancedCustomization ->
               UpsellAdvancedCustomizationTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            is PlusBenefits.Countries ->
                UpsellCountryTablePanel(
                    country = plusBenefits.country,
                    freeCountries = plusBenefits.freeCountries,
                    plusCountriesRounded = plusBenefits.plusCountriesRounded,
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            is PlusBenefits.Devices ->
                UpsellDevicesTablePanel(
                    freeCountries = plusBenefits.freeCountries,
                    plusCountriesRounded = plusBenefits.plusCountriesRounded,
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.NetShield ->
                UpsellNetShieldTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier
                )

            is PlusBenefits.Onboarding ->
                UpsellOnboardingTablePanel(
                    freeCountries = plusBenefits.freeCountries,
                    plusCountriesRounded = plusBenefits.plusCountriesRounded,
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.P2p ->
                UpsellP2pTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.Profiles ->
                UpsellProfilesTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.SecureCore ->
                UpsellSecureCoreTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.Speed ->
                UpsellSpeedTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier
                )

            is PlusBenefits.SplitTunneling ->
                UpsellSplitTunnelingTablePanel(
                    freeCountries = plusBenefits.freeCountries,
                    plusCountriesRounded = plusBenefits.plusCountriesRounded,
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.Streaming ->
                UpsellStreamingTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.StreamingBlocked ->
                UpsellStreamingBlockTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier,
                )

            PlusBenefits.Tor ->
                UpsellTorTablePanel(
                    windowInsets = windowInsets,
                    modifier = tableModifier
                )
        }
    }
}
