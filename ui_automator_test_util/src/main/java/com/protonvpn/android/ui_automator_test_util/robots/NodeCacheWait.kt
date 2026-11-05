/*
 * Copyright (c) 2026. Proton AG
 *
 *  This file is part of ProtonVPN.
 *
 * ProtonVPN is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * ProtonVPN is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with ProtonVPN. If not, see <https://www.gnu.org/licenses/>.
 */

package com.protonvpn.android.ui_automator_test_util.robots

import android.app.UiAutomation
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Condition
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertNotNull
import kotlin.time.Duration

// UiAutomation caches the node tree and refreshes it only on accessibility events. Content that changes without an
// event stays stale in the cache, so the cache is cleared before every poll, not once: a single clear would be
// refilled with the old content if the change happens during the wait.
internal fun waitForObjectClearingNodeCache(selector: BySelector, timeout: Duration) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val uiAutomation = instrumentation.getUiAutomation(Configurator.getInstance().uiAutomationFlags)
    val found = UiDevice.getInstance(instrumentation).wait(
        Condition<UiDevice, UiObject2?> { device ->
            uiAutomation.clearNodeCache()
            device.findObject(selector)
        },
        timeout.inWholeMilliseconds
    )
    assertNotNull("Expected object with selector: $selector to EXIST but it DOES NOT.", found)
}

private fun UiAutomation.clearNodeCache() {
    // Setting the service info clears the node cache; clearCache() needs API 34.
    serviceInfo = serviceInfo
}
