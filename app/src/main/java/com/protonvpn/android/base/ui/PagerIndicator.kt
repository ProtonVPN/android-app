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

package com.protonvpn.android.base.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.protonvpn.android.R
import kotlin.math.abs
import me.proton.core.compose.theme.ProtonTheme

/**
 * Page indicator: the current page is a wide pill, other pages are dots.
 * Changes of currentPage are animated.
 */
@Composable
fun PagerIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val position by animateFloatAsState(currentPage.toFloat(), label = "indicator position")
    PagerIndicator(pageCount, currentPage, { position }, modifier)
}

/**
 * Page indicator that follows the pager while it is being dragged.
 */
@Composable
fun PagerIndicator(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    PagerIndicator(
        pagerState.pageCount,
        pagerState.currentPage,
        { pagerState.currentPage + pagerState.currentPageOffsetFraction },
        modifier
    )
}

/**
 * Page indicator with a fractional position, e.g. 0.5 is half way between the first and second page.
 * [currentPage] is used for accessibility.
 */
@Composable
fun PagerIndicator(
    pageCount: Int,
    currentPage: Int,
    position: () -> Float,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.accessibility_pager_indicator_position, currentPage + 1, pageCount)
    val currentColor = ProtonTheme.colors.textNorm
    val otherColor = ProtonTheme.colors.textWeak.copy(alpha = 0.55f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        // The position is read only in layout and draw to avoid recomposition on every frame while swiping.
        // 1 for the current page, going down to 0 as the page moves one position away.
        val selection = { pageIndex: Int ->
            val currentPosition = position().coerceIn(0f, (pageCount - 1).coerceAtLeast(0).toFloat())
            (1f - abs(currentPosition - pageIndex)).coerceIn(0f, 1f)
        }
        repeat(pageCount) { pageIndex ->
            Spacer(
                modifier = Modifier
                    .layout { measurable, _ ->
                        val width = lerp(6.dp, 32.dp, selection(pageIndex)).roundToPx()
                        val height = 6.dp.roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    }
                    .drawBehind {
                        drawRoundRect(
                            color = lerp(otherColor, currentColor, selection(pageIndex)),
                            cornerRadius = CornerRadius(size.height / 2),
                        )
                    }
            )
        }
    }
}

@ProtonVpnPreview
@Composable
private fun PagerIndicatorPreview() {
    ProtonVpnPreview {
        PagerIndicator(pageCount = 3, currentPage = 1)
    }
}
