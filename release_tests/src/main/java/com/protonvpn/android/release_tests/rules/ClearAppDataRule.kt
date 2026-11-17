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

package com.protonvpn.android.release_tests.rules

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.protonvpn.android.ui_automator_test_util.data.TestConstants
import org.junit.rules.ExternalResource

// Clears data of the app under test before each test. It also stops the app and may reset its
// runtime permissions, so use it before LaunchVpnAppRule and ProtonPermissionsRule.
class ClearAppDataRule : ExternalResource() {

    override fun before() {
        val output = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .executeShellCommand("pm clear ${TestConstants.TEST_PACKAGE}")
        check(output.trim() == "Success") { "Failed to clear app data: $output" }
    }
}
