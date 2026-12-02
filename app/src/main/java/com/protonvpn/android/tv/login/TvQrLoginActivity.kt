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

package com.protonvpn.android.tv.login

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.protonvpn.android.components.BaseTvActivity
import com.protonvpn.android.tv.main.TvMainActivity
import com.protonvpn.android.tv.ui.tvGradientGlowBackground
import dagger.hilt.android.AndroidEntryPoint
import me.proton.core.presentation.compose.tv.theme.ProtonThemeTv
import me.proton.core.presentation.utils.addOnBackPressedCallback

@AndroidEntryPoint
class TvQrLoginActivity : BaseTvActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        addOnBackPressedCallback { onClose() }

        setContent {
            ProtonThemeTv {
                val viewModel: TvQrLoginViewModel = hiltViewModel()
                val viewState by viewModel.viewState.collectAsStateWithLifecycle()
                if (viewState is TvQrLoginViewModel.ViewState.Login.Success) {
                    LaunchedEffect(Unit) {
                        onLoginSuccess()
                    }
                }
                TvQrLoginScreen(
                    viewState = viewState,
                    onCreateNewCode = viewModel::createNewCode,
                    now = viewModel::now,
                    modifier = Modifier
                        .fillMaxSize()
                        .tvGradientGlowBackground(),
                )
            }
        }
    }

    private fun onLoginSuccess() {
        setResult(Activity.RESULT_OK)
        // Replace the whole task with a fresh TvMainActivity. The one that launched login is left showing a spinner
        // and would get stuck on it if it became visible again (e.g. when the new TvMainActivity crashes).
        startActivity(
            Intent(this, TvMainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private fun onClose() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    companion object {
        fun createContract() = object : ActivityResultContract<Unit, ActivityResult>() {
            override fun createIntent(context: Context, input: Unit) =
                Intent(context, TvQrLoginActivity::class.java)
            override fun parseResult(resultCode: Int, intent: Intent?) = ActivityResult(resultCode, null)
        }
    }
}
