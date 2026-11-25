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

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.ProtonVpnPreview
import com.protonvpn.android.base.ui.upsellUnlimitedGradientStart
import com.protonvpn.android.utils.Constants
import me.proton.core.compose.theme.ProtonTheme

/**
 * Scrollable page describing the Proton Unlimited plan.
 *
 * @param unlimitedPlanName display name of the Unlimited plan.
 * @param plusPlanName display name of the VPN plan whose benefits are included in Unlimited.
 */
@Composable
fun UpsellUnlimitedPage(
    unlimitedPlanName: String,
    plusPlanName: String,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.systemBars,
) {
    UpsellScrollablePage(
        topFadeColor = ProtonTheme.colors.upsellUnlimitedGradientStart,
        windowInsets = windowInsets,
        modifier = modifier,
    ) { contentModifier ->
        UpsellComparisonTablePanel(
            title = stringResource(R.string.upsell_unlimited_title, unlimitedPlanName),
            image = {
                Image(painterResource(R.drawable.upsell_header_unlimited), contentDescription = null)
            },
            windowInsets = windowInsets,
            modifier = contentModifier,
        ) {
            // The rows are as wide as the longest one and centered as a whole.
            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                UnlimitedBenefitRow(
                    R.drawable.ic_upsell_product_vpn,
                    stringResource(R.string.upsell_unlimited_benefit_vpn, plusPlanName)
                )
                UnlimitedBenefitRow(
                    R.drawable.ic_upsell_product_mail,
                    stringResource(R.string.upsell_unlimited_benefit_mail)
                )
                UnlimitedBenefitRow(
                    R.drawable.ic_upsell_product_drive,
                    stringResource(R.string.upsell_unlimited_benefit_drive, Constants.UNLIMITED_PLAN_DRIVE_STORAGE_GB)
                )
                UnlimitedBenefitRow(
                    R.drawable.ic_upsell_product_pass,
                    stringResource(R.string.upsell_unlimited_benefit_pass)
                )
            }
        }
    }
}

@Composable
private fun UnlimitedBenefitRow(
    @DrawableRes logoRes: Int,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp)
    ) {
        Image(
            painterResource(logoRes),
            contentDescription = null,
            modifier = Modifier.size(36.dp)
        )
        Text(
            text = text,
            style = ProtonTheme.typography.body2Medium,
        )
    }
}

@ProtonVpnPreview
@Composable
private fun PreviewUpsellUnlimitedPage() {
    ProtonVpnPreview {
        UpsellUnlimitedPage(unlimitedPlanName = "Proton Unlimited", plusPlanName = "VPN Plus")
    }
}
