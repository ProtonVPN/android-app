/*
 * Copyright (c) 2026 Proton AG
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

package com.protonvpn.app.base

import com.protonvpn.android.base.usecases.IsNetworkConnectedImpl
import com.protonvpn.test.shared.MockNetworkManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.proton.core.network.domain.NetworkStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IsNetworkConnectedTests {

    private lateinit var mockNetworkManager: MockNetworkManager

    private lateinit var testScopeUnconfined: TestScope
    private lateinit var testScopeStandard: TestScope

    @Before
    fun setup() {
        testScopeStandard = TestScope(StandardTestDispatcher())
        testScopeUnconfined = TestScope(UnconfinedTestDispatcher())
        mockNetworkManager = MockNetworkManager(NetworkStatus.Unmetered)
    }

    @Test
    fun `returns observed status without querying the system on each call`() = testScopeUnconfined.runTest {
        val isNetworkConnected = IsNetworkConnectedImpl(backgroundScope, mockNetworkManager)
        val initialReads = mockNetworkManager.networkStatusReads

        repeat(5) { assertTrue(isNetworkConnected()) }

        assertEquals(initialReads, mockNetworkManager.networkStatusReads)
    }

    @Test
    fun `follows network status changes`() = testScopeUnconfined.runTest {
        val isNetworkConnected = IsNetworkConnectedImpl(backgroundScope, mockNetworkManager)

        mockNetworkManager.setStatusAndNotify(NetworkStatus.Disconnected)
        assertFalse(isNetworkConnected())

        mockNetworkManager.setStatusAndNotify(NetworkStatus.Metered)
        assertTrue(isNetworkConnected())
    }

    @Test
    fun `falls back to the system status before the first status is observed`() = testScopeStandard.runTest {
        mockNetworkManager.setStatusAndNotify(NetworkStatus.Disconnected)
        val isNetworkConnected = IsNetworkConnectedImpl(backgroundScope, mockNetworkManager)
        assertEquals(0, mockNetworkManager.networkStatusReads)

        assertFalse(isNetworkConnected())
        assertFalse(isNetworkConnected())
        assertEquals(1, mockNetworkManager.networkStatusReads)
    }

    @Test
    fun `observed status replaces the status queried before observation started`() = testScopeStandard.runTest {
        mockNetworkManager.setStatusAndNotify(NetworkStatus.Disconnected)
        val isNetworkConnected = IsNetworkConnectedImpl(backgroundScope, mockNetworkManager)
        assertFalse(isNetworkConnected())

        mockNetworkManager.setStatusAndNotify(NetworkStatus.Unmetered)
        testScheduler.runCurrent()

        assertTrue(isNetworkConnected())
    }

    @Test
    fun `observe emits only changes in connectivity`() = testScopeUnconfined.runTest {
        val isNetworkConnected = IsNetworkConnectedImpl(backgroundScope, mockNetworkManager)
        val values = mutableListOf<Boolean>()
        backgroundScope.launch { isNetworkConnected.observe().toList(values) }

        mockNetworkManager.setStatusAndNotify(NetworkStatus.Metered)
        mockNetworkManager.setStatusAndNotify(NetworkStatus.Disconnected)
        mockNetworkManager.setStatusAndNotify(NetworkStatus.Disconnected)
        mockNetworkManager.setStatusAndNotify(NetworkStatus.Unmetered)

        assertEquals(listOf(true, false, true), values)
    }
}
