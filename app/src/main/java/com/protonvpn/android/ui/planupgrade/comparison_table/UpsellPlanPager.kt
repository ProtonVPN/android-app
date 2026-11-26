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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.protonvpn.android.base.ui.upsellGradientEnd
import com.protonvpn.android.base.ui.upsellGradientMid
import com.protonvpn.android.base.ui.upsellGradientStart
import com.protonvpn.android.base.ui.upsellUnlimitedGradientEnd
import com.protonvpn.android.base.ui.upsellUnlimitedGradientStart
import com.protonvpn.android.ui.planupgrade.PlanModel
import kotlin.math.floor
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import me.proton.core.compose.theme.ProtonTheme

/**
 * Horizontal pager with a page for each plan.
 * The selected plan is controlled by the caller (usually UpgradeDialogViewModel): swiping to a page selects
 * its plan and selecting a plan scrolls the pager to its page.
 *
 * With zero or one plans (e.g. while loading) there is no pager, pageContent is displayed directly.
 */
@Composable
fun UpsellPlanPager(
    pagerState: PagerState,
    plans: List<PlanModel>,
    selectedPlanIndex: Int,
    onPlanSelected: (PlanModel) -> Unit,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    pageContent: @Composable (plan: PlanModel?) -> Unit,
) {
    if (plans.size <= 1) {
        Box(modifier) {
            pageContent(plans.firstOrNull())
        }
    } else {
        val currentPlans by rememberUpdatedState(plans)
        val currentSelectedPlanIndex by rememberUpdatedState(selectedPlanIndex)
        val currentOnPlanSelected by rememberUpdatedState(onPlanSelected)
        val currentUserScrollEnabled by rememberUpdatedState(userScrollEnabled)
        LaunchedEffect(pagerState) {
            // Select the displayed plan whenever scrolling stops. This covers swipes and also scrolls to the selected
            // plan that were interrupted by touch, where the settled page doesn't change.
            snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
                // The initial state is handled by scrolling to selectedPlanIndex below.
                .drop(1)
                .filter { (isScrollInProgress, _) -> !isScrollInProgress }
                .collect { (_, page) ->
                    val plan = currentPlans.getOrNull(page)
                    when {
                        plan == null || page == currentSelectedPlanIndex -> Unit
                        currentUserScrollEnabled -> currentOnPlanSelected(plan)
                        // Selection got disabled during the scroll (e.g. a fling and then a tap on the buy button),
                        // go back to the selected plan.
                        currentSelectedPlanIndex in currentPlans.indices ->
                            pagerState.animateScrollToPage(currentSelectedPlanIndex)
                    }
                }
        }
        // The pager starts on the first page, jump to the initially selected plan without animation.
        var isInitialPageSet by remember(pagerState) { mutableStateOf(false) }
        LaunchedEffect(pagerState, selectedPlanIndex) {
            if (selectedPlanIndex in plans.indices && pagerState.settledPage != selectedPlanIndex) {
                if (isInitialPageSet) pagerState.animateScrollToPage(selectedPlanIndex)
                else pagerState.scrollToPage(selectedPlanIndex)
            }
            isInitialPageSet = true
        }
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
            userScrollEnabled = userScrollEnabled,
            modifier = modifier,
        ) { page ->
            pageContent(plans[page])
        }
    }
}

/**
 * Position of the pager including the drag offset, e.g. 0.5 is halfway between the first and second page.
 */
fun PagerState.pagePosition(): Float = currentPage + currentPageOffsetFraction

/**
 * Colors of the upgrade screen background gradient. All plans use the same gradient shape, only the colors change
 * (and are interpolated while swiping between plans).
 */
@Immutable
data class UpsellGradient(val start: Color, val mid: Color, val end: Color) {
    fun transparent() = UpsellGradient(start.copy(alpha = 0f), mid.copy(alpha = 0f), end.copy(alpha = 0f))

    companion object {
        val plus: UpsellGradient
            @Composable get() = with(ProtonTheme.colors) {
                UpsellGradient(upsellGradientStart, upsellGradientMid, upsellGradientEnd)
            }

        val unlimited: UpsellGradient
            @Composable get() = with(ProtonTheme.colors) {
                UpsellGradient(
                    upsellUnlimitedGradientStart,
                    upsellUnlimitedGradientStart.copy(alpha = upsellUnlimitedGradientStart.alpha / 2),
                    upsellUnlimitedGradientEnd,
                )
            }
    }
}

/**
 * Draws the background gradient of the page at [pagePosition], interpolating the colors of the neighbouring pages
 * while swiping. A null gradient is no background.
 * The position is read only in the draw phase, changing it doesn't cause recomposition.
 */
fun Modifier.upsellBackground(gradients: List<UpsellGradient?>, pagePosition: () -> Float): Modifier =
    drawBehind {
        if (gradients.isEmpty()) return@drawBehind
        val position = pagePosition().coerceIn(0f, gradients.lastIndex.toFloat())
        val index = floor(position).toInt()
        val from = gradients[index]
        val to = gradients.getOrNull(index + 1) ?: from
        val fraction = position - index
        val gradient = when {
            from == null && to == null -> null
            from == null -> lerp(to!!.transparent(), to, fraction)
            to == null -> lerp(from, from.transparent(), fraction)
            else -> lerp(from, to, fraction)
        }
        if (gradient != null) {
            drawRect(
                Brush.verticalGradient(0f to gradient.start, 0.25f to gradient.mid, 0.5f to gradient.end)
            )
        }
    }

private fun lerp(from: UpsellGradient, to: UpsellGradient, fraction: Float) = UpsellGradient(
    lerp(from.start, to.start, fraction),
    lerp(from.mid, to.mid, fraction),
    lerp(from.end, to.end, fraction),
)
