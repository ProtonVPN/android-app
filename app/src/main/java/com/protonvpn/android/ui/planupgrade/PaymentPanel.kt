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

package com.protonvpn.android.ui.planupgrade

import android.app.Activity
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.content.res.Configuration.UI_MODE_TYPE_NORMAL
import androidx.activity.compose.LocalActivity
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastMapNotNull
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.PagerIndicator
import com.protonvpn.android.base.ui.PlaceholderRect
import com.protonvpn.android.base.ui.ProtonSolidButton
import com.protonvpn.android.base.ui.ProtonVpnPreview
import com.protonvpn.android.base.ui.horizontalReveal
import com.protonvpn.android.base.ui.vpnGreen
import com.protonvpn.android.utils.Constants
import kotlin.math.abs
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionStrongUnspecified
import me.proton.core.compose.theme.captionWeak
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.compose.theme.defaultSmallWeak
import me.proton.core.presentation.R as CoreR

@Immutable
data class PaymentPanelState(
    val upgradeState: UpgradeDialogViewModel.State,
    val selectedCycle: PaymentCycle?,
    val onPayClicked: (Activity) -> Unit,
    val onErrorButtonClicked: () -> Unit,
    val onCycleSelected: (PaymentCycle) -> Unit,
    val onPlanSelected: (PlanModel) -> Unit = {},
    val displayedPlans: DisplayedPlans = DisplayedPlans.of(upgradeState),
) {
    // Changing the plan is blocked while plans are not ready or a purchase is in progress.
    val canSelectPlan: Boolean
        get() = upgradeState is UpgradeDialogViewModel.State.PurchaseReady && !upgradeState.inProgress
}

/**
 * Plans to display as pages, e.g. in a pager. Unlike PurchaseReady state, UpgradeDialogViewModel keeps them while
 * plans are reloaded and after a successful purchase so that the page content doesn't change.
 */
@Immutable
data class DisplayedPlans(val plans: List<PlanModel>, val selectedPlanIndex: Int) {
    companion object {
        val None = DisplayedPlans(emptyList(), -1)

        fun of(state: UpgradeDialogViewModel.State): DisplayedPlans =
            if (state is UpgradeDialogViewModel.State.PurchaseReady) {
                DisplayedPlans(state.allPlans, state.allPlans.indexOf(state.selectedPlan))
            } else {
                None
            }
    }
}

@Composable
fun PaymentPanel(
    viewState: PaymentPanelState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    planPagerPosition: (() -> Float)? = null,
) {
    val upgradeState = viewState.upgradeState
    if (upgradeState == UpgradeDialogViewModel.State.Initializing)
        return

    Column(
        modifier = modifier
            .semantics { testTagsAsResourceId = true } // Enables UI Automator tests.
            .testTag("paymentPanel")
    ) {
        val selectPlanText = @Composable {
            Text(
                modifier = Modifier.padding(bottom = 4.dp),
                text = stringResource(R.string.payment_select_your_plan),
                style = ProtonTheme.typography.defaultSmallWeak
            )
        }

        // The switcher is designed for two plans (Plus and Unlimited). More plans indicate a misconfigured offer
        // (logged by UpgradeDialogViewModel), they can still be selected by swiping.
        val hasPlanSwitcher =
            upgradeState is UpgradeDialogViewModel.State.PurchaseReady && upgradeState.allPlans.size == 2
        Row(
            modifier = Modifier
                // The plan switcher has a 48dp touch target, make its content appear 16dp from the top.
                .padding(top = if (hasPlanSwitcher) 4.dp else 16.dp)
                .animateContentSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val renewInfoModifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
            when (upgradeState) {
                is UpgradeDialogViewModel.State.Initializing -> {}
                is UpgradeDialogViewModel.State.LoadingPlans -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (upgradeState.expectedCycleCount > 1) {
                            selectPlanText()
                        }
                        repeat(upgradeState.expectedCycleCount) { CycleSelectionPlaceholderRow() }
                        RenewInfoText(
                            "",
                            modifier = renewInfoModifier.alpha(0f)
                        )
                    }
                }
                is UpgradeDialogViewModel.State.PurchaseReady -> {
                    val cycles = upgradeState.selectedPlan.cycles
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hasPlanSwitcher) {
                            PlanSwitcher(
                                plans = upgradeState.allPlans,
                                selectedPlanIndex = upgradeState.allPlans.indexOf(upgradeState.selectedPlan),
                                onPlanSelected = viewState.onPlanSelected,
                                enabled = viewState.canSelectPlan,
                                pagerPosition = planPagerPosition,
                            )
                        } else if (cycles.size > 1) {
                            selectPlanText()
                        }
                        cycles.forEach { cycle ->
                            val paymentCycle = cycle.cycle.paymentCycle
                            CycleComposable(
                                cycleInfo = cycle,
                                isSelected = paymentCycle == viewState.selectedCycle,
                                onCycleSelected = viewState.onCycleSelected,
                                modifier = Modifier.testTag("cycle${paymentCycle.toISO8601()}")
                            )
                        }

                        val selectedCycleInfo = cycles.firstOrNull { it.cycle.paymentCycle == viewState.selectedCycle }
                        if (selectedCycleInfo != null) {
                            RenewInfo(
                                selectedCycleInfo = selectedCycleInfo,
                                allCycleInfos = cycles,
                                modifier = renewInfoModifier
                                    .align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }
                is UpgradeDialogViewModel.State.LoadError,
                is UpgradeDialogViewModel.State.UpgradeDisabled,
                is UpgradeDialogViewModel.State.PurchaseSuccess-> Unit
            }
        }

        val activity = LocalActivity.current
        val onClick: () -> Unit = when(upgradeState) {
            is UpgradeDialogViewModel.State.Initializing,
            is UpgradeDialogViewModel.State.LoadingPlans,
            is UpgradeDialogViewModel.State.PurchaseSuccess -> { {} }

            is UpgradeDialogViewModel.State.PurchaseReady -> {
                if (activity != null) { { viewState.onPayClicked(activity) } } else { {} }
            }
            is UpgradeDialogViewModel.State.LoadError -> viewState.onErrorButtonClicked
            is UpgradeDialogViewModel.State.UpgradeDisabled -> onClose
        }
        ProtonSolidButton(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(top = 16.dp, bottom = 8.dp),
            contained = false,
            loading = upgradeState.inProgress,
            onClick = onClick
        ) {
            when (upgradeState) {
                is UpgradeDialogViewModel.State.PurchaseSuccess,
                is UpgradeDialogViewModel.State.Initializing -> {
                    /* empty button */
                }
                is UpgradeDialogViewModel.State.LoadingPlans -> {
                    Text(stringResource(R.string.payment_button_get_plan, Constants.CURRENT_PLUS_PLAN_LABEL))
                }
                is UpgradeDialogViewModel.State.PurchaseReady -> {
                    val selectedCycleInfo = upgradeState.selectedPlan.cycles
                        .find { it.cycle.paymentCycle == viewState.selectedCycle }
                    val buttonText = if (selectedCycleInfo?.priceInfo?.hasDiscountPrice == true) {
                        stringResource(R.string.payment_button_claim_offer)
                    } else {
                        stringResource(R.string.payment_button_get_plan, upgradeState.selectedPlan.displayName)
                    }
                    Text(buttonText)
                }
                is UpgradeDialogViewModel.State.LoadError ->
                    Text(stringResource(R.string.try_again))
                is UpgradeDialogViewModel.State.UpgradeDisabled ->
                    Text(stringResource(R.string.close))
            }
        }
    }
}

/**
 * Switcher between two plans: one on each side and a page indicator in between.
 */
@Composable
private fun PlanSwitcher(
    plans: List<PlanModel>,
    selectedPlanIndex: Int,
    onPlanSelected: (PlanModel) -> Unit,
    enabled: Boolean,
    pagerPosition: (() -> Float)?,
    modifier: Modifier = Modifier,
) {
    // Follow the pager while it's dragged, without a pager animate selection changes.
    val animatedPosition by animateFloatAsState(selectedPlanIndex.toFloat(), label = "plan switcher position")
    val position: () -> Float = pagerPosition ?: { animatedPosition }
    // 1 when the plan at index is fully displayed, going down to 0 as the pager moves one page away.
    val selection = { index: Int -> (1f - abs(position() - index)).coerceIn(0f, 1f) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
    ) {
        val first = plans.first()
        val last = plans.last()
        PlanSwitcherItem(
            plan = first,
            isSelected = selectedPlanIndex == 0,
            chevronStart = true,
            chevronVisibility = { 1f - selection(0) },
            enabled = enabled,
            onClick = { onPlanSelected(first) },
        )
        PagerIndicator(pageCount = plans.size, currentPage = selectedPlanIndex, position = position)
        PlanSwitcherItem(
            plan = last,
            isSelected = selectedPlanIndex == plans.lastIndex,
            chevronStart = false,
            chevronVisibility = { 1f - selection(plans.lastIndex) },
            enabled = enabled,
            onClick = { onPlanSelected(last) },
        )
    }
}

@Composable
private fun PlanSwitcherItem(
    plan: PlanModel,
    isSelected: Boolean,
    chevronStart: Boolean,
    chevronVisibility: () -> Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (label, iconRes) = when {
        plan.isPlus -> Constants.CURRENT_PLUS_PLAN_LABEL to R.drawable.ic_plan_vpn_plus
        plan.isUnlimited -> Constants.CURRENT_BUNDLE_PLAN_SHORT_LABEL to R.drawable.ic_plan_unlimited
        else -> plan.displayName to null
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(ProtonTheme.shapes.small)
            .selectable(selected = isSelected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .heightIn(min = 48.dp)
            // Padding on the side facing the page indicator, inside the touch target.
            .padding(start = if (chevronStart) 0.dp else 8.dp, end = if (chevronStart) 8.dp else 0.dp)
    ) {
        if (chevronStart) PlanSwitcherChevron(atStart = true, visibility = chevronVisibility)
        if (iconRes != null) {
            Image(
                painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier
                    .size(24.dp)
                    .alpha(if (isSelected) 1f else 0.6f)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = if (isSelected) ProtonTheme.typography.body2Medium else ProtonTheme.typography.body2Regular,
            color = if (isSelected) ProtonTheme.colors.textNorm else ProtonTheme.colors.textWeak,
        )
        if (!chevronStart) PlanSwitcherChevron(atStart = false, visibility = chevronVisibility)
    }
}

/**
 * Chevron pointing towards the plan that isn't displayed. It fades in and out and the plan icon and label move to
 * make space for it.
 */
@Composable
private fun PlanSwitcherChevron(atStart: Boolean, visibility: () -> Float) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Slide in from the outer edge.
        modifier = Modifier.horizontalReveal(visibility, anchor = if (atStart) Alignment.End else Alignment.Start)
    ) {
        if (!atStart) Spacer(Modifier.width(4.dp))
        Icon(
            painterResource(CoreR.drawable.ic_proton_chevron_tiny_right),
            contentDescription = null,
            tint = ProtonTheme.colors.iconWeak,
            modifier = Modifier.rotate(if (atStart) 180f else 0f)
        )
        if (atStart) Spacer(Modifier.width(4.dp))
    }
}

@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
@Composable
fun RenewInfo(
    selectedCycleInfo: UpgradeDialogViewModel.CycleViewInfo,
    allCycleInfos: List<UpgradeDialogViewModel.CycleViewInfo>,
    modifier: Modifier = Modifier
) {
    val displayedText = renewInfoText(selectedCycleInfo)
    if (displayedText != null) {
        val allTexts = allCycleInfos.fastMapNotNull { renewInfoText(it) }
        WithMinHeightOf(
            minHeightContent = {
                Box {
                    allTexts.forEach { RenewInfoText(it) }
                }
            },
            modifier
        ) {
            RenewInfoText(
                renewInfoText = displayedText,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("renewInfoText")
            )
        }
    }
}

@Composable
private fun RenewInfoText(
    renewInfoText: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = renewInfoText,
        style = ProtonTheme.typography.captionWeak,
        textAlign = TextAlign.Center,
        modifier = modifier
    )
}

@Composable
private fun CycleComposable(
    cycleInfo: UpgradeDialogViewModel.CycleViewInfo,
    isSelected: Boolean,
    onCycleSelected: (PaymentCycle) -> Unit,
    modifier: Modifier = Modifier
) {
    val paymentCycle = cycleInfo.cycle.paymentCycle
    CycleSelectionRow(
        isSelected,
        onSelected = { onCycleSelected(paymentCycle) },
        modifier
    ) {
        Text(
            cycleLabelStringResource(paymentCycle),
            style = ProtonTheme.typography.defaultNorm
        )
        cycleInfo.priceInfo.savePercent?.let {
            Text(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .background(
                        ProtonTheme.colors.vpnGreen,
                        RoundedCornerShape(size = ProtonDimens.DefaultCornerRadius)
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                text = "$it%",
                style = ProtonTheme.typography.captionStrongUnspecified,
                color = ProtonTheme.colors.textInverted,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        with(cycleInfo) {
            PricingCycleInfo(
                priceInfo.formattedPrice,
                priceInfo.formattedPerMonthPrice,
                modifier = Modifier.testTag("prices")
            ) { text, style -> Text(text, style = style) }
        }
    }
}

@Composable
private inline fun CycleSelectionPlaceholderRow(
    modifier: Modifier = Modifier
) {
    CycleSelectionRow(isSelected = false, onSelected = null, modifier = modifier) {
        PlaceholderRect(width = 120.dp)
        Spacer(modifier = Modifier.weight(1f))
        PlaceholderRect()
    }
}


@Composable
private fun CycleSelectionRow(
    isSelected: Boolean,
    onSelected: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(size = ProtonDimens.LargeCornerRadius)
    val borderModifier = if (isSelected) {
        Modifier
            .border(2.dp, ProtonTheme.colors.textNorm, shape)
            .background(ProtonTheme.colors.backgroundSecondary, shape)
    } else {
        Modifier.border(1.dp, ProtonTheme.colors.separatorNorm, shape)
    }
    val clickModifier = if (onSelected != null) Modifier.clickable(onClick = onSelected) else Modifier

    WithMinHeightOf(
        minHeightContent = {
            PricingCycleInfo("123", "123") { text, style -> Text(text, style = style) }
        },
        modifier = modifier
            .then(borderModifier)
            .clip(shape)
            .then(clickModifier)
            .padding(vertical = 12.dp, horizontal = 16.dp)
            .height(IntrinsicSize.Max),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxHeight(),
            content = content
        )
    }
}

@ProtonVpnPreview
@Composable
private fun PreviewPlan() {
    ProtonVpnPreview {
        val cycles = listOf(
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Year(1), PaymentRecurrence.Finite(2)),
                priceInfo = UpgradeDialogViewModel.PriceInfo(
                    "$120.00",
                    formattedPerMonthPrice = "$10.00",
                    savePercent = -37,
                    hasDiscountPrice = true
                )
            ),
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Month(2), PaymentRecurrence.Infinite),
                priceInfo = UpgradeDialogViewModel.PriceInfo("$15.99", hasDiscountPrice = false)
            ),
        )
        val plan = PlanModel("VPN Plus", "vpn2022", "USD", cycles, PaymentCycle.Year(1))
        PaymentPanel(
            viewState = PaymentPanelState(
                UpgradeDialogViewModel.State.PurchaseReady(
                    allPlans = listOf(plan),
                    selectedPlan = plan,
                    inProgress = false,
                ),
                selectedCycle = PaymentCycle.Year(1),
                {}, {}, {},
            ),
            onClose = {}
        )
    }
}

@ProtonVpnPreview
@Composable
private fun PreviewPlanWithWelcomePrice() {
    ProtonVpnPreview {
        val cycles = listOf(
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Year(1), PaymentRecurrence.Finite(1)),
                priceInfo = UpgradeDialogViewModel.PriceInfo(
                    "$120.00",
                    formattedPerMonthPrice = null,
                    savePercent = -37,
                    formattedRenewPrice = "$150",
                    hasDiscountPrice = true
                )
            ),
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Month(1), PaymentRecurrence.Infinite),
                priceInfo = UpgradeDialogViewModel.PriceInfo("$15.99", hasDiscountPrice = false)
            ),
        )
        val plan = PlanModel("VPN Plus", "vpn2022", "USD", cycles, PaymentCycle.Year(1))
        PaymentPanel(
            viewState = PaymentPanelState(
                UpgradeDialogViewModel.State.PurchaseReady(
                    allPlans = listOf(plan),
                    selectedPlan = plan,
                    inProgress = false,
                ),
                selectedCycle = PaymentCycle.Year(1),
                {}, {}, {},
            ),
            onClose = {}
        )
    }
}

@ProtonVpnPreview
@Preview(name = "Large_Text", fontScale = 2f, uiMode = UI_MODE_NIGHT_YES or UI_MODE_TYPE_NORMAL)
@Composable
private fun PreviewTwoPlansFirstSelected() {
    PreviewTwoPlans(selectedPlanIndex = 0)
}

@ProtonVpnPreview
@Preview(name = "Large_Text", fontScale = 2f, uiMode = UI_MODE_NIGHT_YES or UI_MODE_TYPE_NORMAL)
@Composable
private fun PreviewTwoPlansLastSelected() {
    PreviewTwoPlans(selectedPlanIndex = 1)
}

@Composable
private fun PreviewTwoPlans(selectedPlanIndex: Int) {
    ProtonVpnPreview {
        fun cycles(yearPrice: String, monthPrice: String) = listOf(
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Year(1), PaymentRecurrence.Infinite),
                priceInfo = UpgradeDialogViewModel.PriceInfo(yearPrice, hasDiscountPrice = false, savePercent = -35),
            ),
            UpgradeDialogViewModel.CycleViewInfo(
                productId = "ProductId",
                offerToken = "OfferToken",
                cycle = PlanCycle(PaymentCycle.Month(1), PaymentRecurrence.Infinite),
                priceInfo = UpgradeDialogViewModel.PriceInfo(monthPrice, hasDiscountPrice = false),
            ),
        )
        val plans = listOf(
            PlanModel("VPN Plus", "vpn2022", "USD", cycles("$85.00", "$11.00"), PaymentCycle.Year(1)),
            PlanModel("Proton Unlimited", "bundle2022", "USD", cycles("$170.00", "$22.00"), PaymentCycle.Year(1)),
        )
        PaymentPanel(
            viewState = PaymentPanelState(
                UpgradeDialogViewModel.State.PurchaseReady(
                    allPlans = plans,
                    selectedPlan = plans[selectedPlanIndex],
                    inProgress = false,
                ),
                selectedCycle = PaymentCycle.Year(1),
                {}, {}, {},
            ),
            onClose = {}
        )
    }
}

@ProtonVpnPreview
@Composable
private fun PreviewLoadingPlans() {
    ProtonVpnPreview {
        PaymentPanel(
            viewState = PaymentPanelState(
                UpgradeDialogViewModel.State.LoadingPlans(2),
                null,
                {}, {}, {},
            ),
            onClose = {},
        )
    }
}
