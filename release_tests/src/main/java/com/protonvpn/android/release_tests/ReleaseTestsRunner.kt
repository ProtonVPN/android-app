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

package com.protonvpn.android.release_tests

import android.content.Context
import android.content.ContextWrapper
import androidx.test.runner.AndroidJUnitRunner
import com.protonvpn.android.ui_automator_test_util.data.TestConstants

/**
 * The tests instrument their own package (see AndroidManifest.xml) so that the app under test runs
 * unmodified in its own process. This runner makes the target context point at the app under test
 * so that code identifying the tested app by the target context (e.g. "product" and "app_version"
 * labels reported to Loki by Proton Core's test-performance library) still reports the VPN app.
 *
 * The target context belongs to another package: don't use it for files, databases or permission
 * checks.
 */
class ReleaseTestsRunner : AndroidJUnitRunner() {

    private val appUnderTestContext: Context by lazy {
        AppUnderTestContext(context.createPackageContext(TestConstants.TEST_PACKAGE, 0))
    }

    override fun getTargetContext(): Context = appUnderTestContext

    private class AppUnderTestContext(base: Context) : ContextWrapper(base) {
        // The app's Application object doesn't exist in this process. Return this context so that
        // ApplicationProvider.getApplicationContext() works.
        override fun getApplicationContext(): Context = this
    }
}
