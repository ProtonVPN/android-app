/*
 * Copyright (c) 2024. Proton AG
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

package com.protonvpn.app.testRules

import androidx.test.core.app.ApplicationProvider
import com.protonvpn.TestSettings
import com.protonvpn.android.ProtonApplication
import com.protonvpn.android.utils.Storage
import com.protonvpn.test.shared.MockSharedPreference
import dagger.hilt.android.testing.HiltAndroidRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.shadows.ShadowLog

class RobolectricHiltAndroidRule(testInstance: Any) : TestRule {

    private val hiltAndroidRule = HiltAndroidRule(testInstance)

    override fun apply(base: Statement, description: Description): Statement {
        val statement = object : Statement() {
            override fun evaluate() {
                // Redirect robolectric logs to console
                ShadowLog.stream = System.out

                // For robo tests we don't create application. Do static initialization here -
                // hopefully we'll get rid of static init soon.
                ProtonApplication.setAppContextForTest(ApplicationProvider.getApplicationContext())
                Storage.setPreferences(MockSharedPreference())

                base.evaluate()

                Storage.clearAllPreferencesSync()
                TestSettings.reset()
                // TestAppModule sets a test Main dispatcher. Reset it so that its scheduler (and virtual time)
                // doesn't leak into test dispatchers created by subsequent tests.
                Dispatchers.resetMain()
            }
        }
        return hiltAndroidRule.apply(statement, description)
    }

    fun inject() {
        hiltAndroidRule.inject()
    }
}
