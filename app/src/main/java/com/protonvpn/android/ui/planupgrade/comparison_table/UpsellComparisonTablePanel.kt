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
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.protonvpn.android.base.ui.BoxWithVerticalScrollEdgeFade
import com.protonvpn.android.base.ui.horizontalPaddingForWindowSize
import com.protonvpn.android.base.ui.largeScreenContentPadding
import com.protonvpn.android.utils.mixDstOver
import me.proton.core.compose.component.VerticalSpacer
import me.proton.core.compose.theme.ProtonTheme

@Composable
fun UpsellComparisonTablePanel(
    @StringRes titleRes: Int,
    @DrawableRes imageRes: Int,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.systemBars,
    @StringRes descriptionRes: Int? = null,
    content: @Composable () -> Unit,
) {
    UpsellComparisonTablePanel(
        title = stringResource(titleRes),
        description = descriptionRes?.let { stringResource(it) },
        image = @Composable {
            Image(
                painterResource(imageRes),
                contentDescription = null,
            )
        },
        modifier = modifier,
        windowInsets = windowInsets,
        content = content
    )
}

@Composable
fun UpsellComparisonTablePanel(
    title: String,
    image: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.systemBars,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .padding(top = 16.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
    ) {
        Spacer(
            modifier = Modifier
                .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Top))
        )
        image()
        VerticalSpacer(height = 12.dp)
        Text(
            text = title,
            style = ProtonTheme.typography.hero,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            VerticalSpacer(height = 12.dp)
            Text(
                text = description,
                style = ProtonTheme.typography.body1Regular,
                color = ProtonTheme.colors.textWeak,
                textAlign = TextAlign.Center,
            )
        }
        VerticalSpacer(height = 24.dp)

        content()
    }
}

/**
 * Vertically scrollable page of the upgrade screen with fading edges.
 * [content] needs to apply the provided modifier.
 */
@Composable
fun UpsellScrollablePage(
    topFadeColor: Color,
    windowInsets: WindowInsets,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable (Modifier) -> Unit,
) {
    val scrollState = rememberScrollState(initial = 0)
    BoxWithVerticalScrollEdgeFade(
        scrollableState = scrollState,
        topFadeColor = mixDstOver(topFadeColor, ProtonTheme.colors.backgroundNorm),
        topFadeHeight = 72.dp + windowInsets.asPaddingValues().calculateTopPadding(),
        contentAlignment = contentAlignment,
        modifier = modifier,
    ) {
        content(
            Modifier
                .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal))
                .verticalScroll(scrollState)
                .largeScreenContentPadding()
                .horizontalPaddingForWindowSize(medium = 56.dp)
        )
    }
}

