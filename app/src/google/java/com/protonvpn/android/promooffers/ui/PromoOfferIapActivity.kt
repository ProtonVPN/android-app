/*
 * Copyright (c) 2025. Proton AG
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

package com.protonvpn.android.promooffers.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.protonvpn.android.R
import com.protonvpn.android.base.ui.SimpleTopAppBar
import com.protonvpn.android.base.ui.TopAppBarCloseIcon
import com.protonvpn.android.base.ui.copy
import com.protonvpn.android.base.ui.largeScreenContentPadding
import com.protonvpn.android.base.ui.theme.VpnTheme
import com.protonvpn.android.base.ui.theme.enableEdgeToEdgeVpn
import com.protonvpn.android.components.BaseActivityV2
import com.protonvpn.android.logging.LogCategory
import com.protonvpn.android.logging.LogLevel
import com.protonvpn.android.logging.ProtonLogger
import com.protonvpn.android.redesign.base.ui.ProtonSnackbar
import com.protonvpn.android.redesign.base.ui.ProtonSnackbarType
import com.protonvpn.android.redesign.base.ui.showSnackbar
import com.protonvpn.android.telemetry.UpgradeSource
import com.protonvpn.android.ui.planupgrade.PaymentPanel
import com.protonvpn.android.ui.planupgrade.PaymentPanelState
import com.protonvpn.android.ui.planupgrade.PlanModel
import com.protonvpn.android.ui.planupgrade.UpgradeActivityHelper
import com.protonvpn.android.ui.planupgrade.UpgradeDialogViewModel
import com.protonvpn.android.ui.planupgrade.comparison_table.UpsellGradient
import com.protonvpn.android.ui.planupgrade.comparison_table.UpsellPlanPager
import com.protonvpn.android.ui.planupgrade.comparison_table.UpsellUnlimitedPage
import com.protonvpn.android.ui.planupgrade.comparison_table.pagePosition
import com.protonvpn.android.ui.planupgrade.comparison_table.upsellBackground
import com.protonvpn.android.ui.planupgrade.getPaymentErrorString
import com.protonvpn.android.ui.planupgrade.plusPlanDisplayName
import com.protonvpn.android.utils.isNightMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@AndroidEntryPoint
class PromoOfferIapActivity : BaseActivityV2() {

    private val viewModel by viewModels<PromoOfferIapViewModel>()
    private val upgradeViewModel by viewModels<UpgradeDialogViewModel>()
    private val upgradeActivityHelper = UpgradeActivityHelper(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdgeVpn()
        super.onCreate(savedInstanceState)
        val bgImageUrl = mutableStateOf<String?>(null)
        val bgImageContentDescription = mutableStateOf<String?>(null)
        val snackbarHostState = SnackbarHostState()
        upgradeViewModel.eventErrorMessage.receiveAsFlow()
            .flowWithLifecycle(lifecycle)
            .onEach { error ->
                val snackbarString = error.getPaymentErrorString(this)
                snackbarHostState.showSnackbar(snackbarString, type = ProtonSnackbarType.ERROR)
            }
            .launchIn(lifecycleScope)
        setContent {
            VpnTheme {
                PromoOfferIap(
                    bgImageUrl = bgImageUrl.value,
                    bgImageContentDescription = bgImageContentDescription.value,
                    paymentPanelState = upgradeViewModel.fullPanelState.collectAsStateWithLifecycle().value,
                    snackbarHostState = snackbarHostState,
                    onPlanSelected = upgradeViewModel::selectPlan,
                    onClose = ::finish
                )
            }
        }

        lifecycleScope.launch {
            val notificationId = getNotificationId(intent)
            val offer = notificationId?.let {
                viewModel.getOfferViewState(
                    it,
                    PromoOfferImage.getPictureMaxSize(this@PromoOfferIapActivity).width
                )
            }
            if (offer == null) {
                Toast.makeText(this@PromoOfferIapActivity, R.string.something_went_wrong, Toast.LENGTH_SHORT).show()
                ProtonLogger.logCustom(LogLevel.ERROR, LogCategory.UI, "No notification with ID $notificationId")
                finish()
            } else {
                bgImageUrl.value =
                    if (resources.configuration.isNightMode()) offer.imageUrlDark else offer.imageUrlLight
                bgImageContentDescription.value = offer.imageContentDescription
                upgradeViewModel.loadPlansForNotification(
                    offer.iapParams,
                    shouldReportTelemetry = savedInstanceState == null,
                    upgradeSource = UpgradeSource.PROMO_OFFER,
                    upgradeTrigger = offer.upgradeTrigger,
                    notificationReference = offer.notificationReference,
                )
            }
        }
        upgradeActivityHelper.onCreate(upgradeViewModel)
    }

    companion object {
        private const val EXTRA_NOTIFICATION_ID = "id"

        private fun getNotificationId(intent: Intent): String? =
            intent.getStringExtra(EXTRA_NOTIFICATION_ID)

        fun launch(context: Context, notificationId: String) {
            val intent = Intent(context, PromoOfferIapActivity::class.java).apply {
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PromoOfferIap(
    bgImageUrl: String?,
    bgImageContentDescription: String?,
    paymentPanelState: PaymentPanelState,
    snackbarHostState: SnackbarHostState,
    onPlanSelected: (PlanModel) -> Unit,
    onClose: () -> Unit,
) {
    val (plans, selectedPlanIndex) = paymentPanelState.displayedPlans
    val pagerState = rememberPagerState { plans.size }
    val hasMultiplePlans = plans.size > 1
    // The campaign image pages have no gradient, only the Unlimited page gets its gradient.
    // With only the Unlimited plan the campaign image is displayed.
    val gradients = plans.map {
        if (hasMultiplePlans && it.isUnlimited) UpsellGradient.unlimited else null
    }
    Scaffold(
        // The gradient is drawn behind the Scaffold, so the container needs to be transparent.
        modifier = Modifier
            .background(MaterialTheme.colorScheme.background)
            .upsellBackground(gradients, pagerState::pagePosition),
        containerColor = Color.Transparent,
        topBar = {
            SimpleTopAppBar(
                title = {},
                navigationIcon = { TopAppBarCloseIcon(onClose) },
                backgroundColor = Color.Transparent,
            )
        },
        bottomBar = {
            PaymentPanel(
                viewState = paymentPanelState,
                onClose = onClose,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .largeScreenContentPadding()
                    .padding(horizontal = 16.dp)
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                snackbar = { snackbarData -> ProtonSnackbar(snackbarData = snackbarData) },
            )
        },
    ) { paddingValues ->
        UpsellPlanPager(
            pagerState = pagerState,
            plans = plans,
            selectedPlanIndex = selectedPlanIndex,
            onPlanSelected = onPlanSelected,
            userScrollEnabled = paymentPanelState.canSelectPlan,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues.copy(top = 0.dp))
        ) { plan ->
            when {
                hasMultiplePlans && plan?.isUnlimited == true -> {
                    UpsellUnlimitedPage(
                        unlimitedPlanName = plan.displayName,
                        plusPlanName = plans.plusPlanDisplayName(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                bgImageUrl != null -> {
                    GlideImage(
                        bgImageUrl,
                        contentDescription = bgImageContentDescription,
                        contentScale = ContentScale.Inside,
                        modifier = Modifier
                            .fillMaxSize()
                            .largeScreenContentPadding()
                            .verticalScroll(rememberScrollState())
                    )
                }

                else ->
                    Box(modifier = Modifier.fillMaxSize())
            }
        }
    }
}
