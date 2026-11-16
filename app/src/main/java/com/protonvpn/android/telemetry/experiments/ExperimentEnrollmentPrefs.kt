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

package com.protonvpn.android.telemetry.experiments

import android.content.SharedPreferences
import androidx.core.content.edit
import com.protonvpn.android.utils.SharedPreferencesProvider
import dagger.Reusable
import javax.inject.Inject

/**
 * Remembers which experiments this installation has reported enrollment for, so that
 * experiment_enrolled is sent once per installation instead of on every app start.
 * Clearing app data resets it together with the installation ID.
 */
@Reusable
class ExperimentEnrollmentPrefs @Inject constructor(
    private val prefsProvider: SharedPreferencesProvider,
) {
    private val preferences: SharedPreferences get() = prefsProvider.getPrefs(PREFS_NAME)

    /**
     * Records enrollment in the experiment identified by [experimentId] (use its measurement group).
     * @return true the first time it's called for [experimentId] on this installation, false afterwards.
     */
    fun markEnrolled(experimentId: String): Boolean {
        val enrolled = preferences.getStringSet(KEY_ENROLLED_EXPERIMENTS, null).orEmpty()
        if (experimentId in enrolled) return false
        preferences.edit { putStringSet(KEY_ENROLLED_EXPERIMENTS, enrolled + experimentId) }
        return true
    }

    companion object {
        private const val PREFS_NAME = "ExperimentEnrollmentPrefs"
        private const val KEY_ENROLLED_EXPERIMENTS = "enrolledExperiments"
    }
}
