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

package com.protonvpn.app.installreferrer.usecases

import com.protonvpn.android.installreferrer.InstallReferrer
import com.protonvpn.android.installreferrer.data.InstallReferrerStorage
import com.protonvpn.android.installreferrer.usecases.FetchInstallReferrer
import com.protonvpn.android.installreferrer.usecases.GetInstallReferrerImpl
import com.protonvpn.test.shared.InMemoryDataStoreFactory
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class GetInstallReferrerTests {

    @MockK
    private lateinit var mockFetchInstallReferrer: FetchInstallReferrer

    private lateinit var testScope: TestScope
    private lateinit var storage: InstallReferrerStorage
    private lateinit var getInstallReferrer: GetInstallReferrerImpl

    private val installReferrer = InstallReferrer(
        referrer = "utm_source=google-play&utm_medium=organic",
        installBeginTimestampSeconds = 1_000L,
    )

    @Before
    fun setUp() {
        MockKAnnotations.init(this)
        testScope = TestScope(UnconfinedTestDispatcher())
        storage = InstallReferrerStorage(testScope.backgroundScope, InMemoryDataStoreFactory())
        getInstallReferrer = GetInstallReferrerImpl(testScope.backgroundScope, storage, mockFetchInstallReferrer)
    }

    @Test
    fun `when referrer is fetched successfully then it is stored and not fetched again`() = testScope.runTest {
        coEvery { mockFetchInstallReferrer() } returns installReferrer

        assertEquals(installReferrer, getInstallReferrer())
        assertEquals(installReferrer, getInstallReferrer())
        assertEquals(installReferrer, storage.get().installReferrer)
        coVerify(exactly = 1) { mockFetchInstallReferrer() }
    }

    @Test
    fun `when fetching fails then it is retried on next call`() = testScope.runTest {
        coEvery { mockFetchInstallReferrer() } returns null

        assertNull(getInstallReferrer())

        coEvery { mockFetchInstallReferrer() } returns installReferrer
        assertEquals(installReferrer, getInstallReferrer())
        coVerify(exactly = 2) { mockFetchInstallReferrer() }
    }

    @Test
    fun `when fetching is slow then caller can stop waiting and the referrer is stored once fetched`() =
        testScope.runTest {
            val fetchResult = CompletableDeferred<InstallReferrer?>()
            coEvery { mockFetchInstallReferrer() } coAnswers { fetchResult.await() }

            assertNull(withTimeoutOrNull(2.seconds) { getInstallReferrer() })

            fetchResult.complete(installReferrer)
            assertEquals(installReferrer, getInstallReferrer())
            assertEquals(installReferrer, storage.get().installReferrer)
            coVerify(exactly = 1) { mockFetchInstallReferrer() }
        }

    @Test
    fun `concurrent callers share a single fetch`() = testScope.runTest {
        val fetchResult = CompletableDeferred<InstallReferrer?>()
        coEvery { mockFetchInstallReferrer() } coAnswers { fetchResult.await() }

        val first = async { getInstallReferrer() }
        val second = async { getInstallReferrer() }
        fetchResult.complete(installReferrer)

        assertEquals(installReferrer, first.await())
        assertEquals(installReferrer, second.await())
        coVerify(exactly = 1) { mockFetchInstallReferrer() }
    }
}
