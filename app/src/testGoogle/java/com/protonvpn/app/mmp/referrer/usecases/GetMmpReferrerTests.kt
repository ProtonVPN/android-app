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

package com.protonvpn.app.mmp.referrer.usecases

import com.protonvpn.android.installreferrer.InstallReferrer
import com.protonvpn.android.mmp.FakeIsMmpFeatureFlagEnabled
import com.protonvpn.android.mmp.referrer.data.MmpReferrerStorage
import com.protonvpn.android.mmp.referrer.usecases.GetMmpReferrer
import com.protonvpn.app.installreferrer.FakeGetInstallReferrer
import com.protonvpn.app.mmp.referrer.TestMmpReferrer
import com.protonvpn.test.shared.InMemoryDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GetMmpReferrerTests {

    private val fakeGetInstallReferrer = FakeGetInstallReferrer()

    private lateinit var isMmpEnabled: FakeIsMmpFeatureFlagEnabled

    private lateinit var mmpReferrerStorage: MmpReferrerStorage

    private lateinit var testScope: TestScope

    private lateinit var getMmpReferrer: GetMmpReferrer

    @Before
    fun setUp() {
        isMmpEnabled = FakeIsMmpFeatureFlagEnabled(enabled = true)

        testScope = TestScope(context = UnconfinedTestDispatcher())

        mmpReferrerStorage = MmpReferrerStorage(
            mainScope = testScope.backgroundScope,
            localDataStoreFactory = InMemoryDataStoreFactory(),
        )

        getMmpReferrer = GetMmpReferrer(
            isMmpEnabled = isMmpEnabled,
            mmpReferrerStorage = mmpReferrerStorage,
            getInstallReferrer = fakeGetInstallReferrer,
        )
    }

    @Test
    fun `GIVEN feature flag enabled AND no referrer stored locally WHEN getting referrer THEN return referrer from install referrer`() = testScope.runTest {
        isMmpEnabled.setEnabled(isEnabled = true)
        val referrerLink = "utm_source=google-play&utm_medium=organic"
        fakeGetInstallReferrer.installReferrer = InstallReferrer(referrer = referrerLink)

        val referrer = getMmpReferrer()

        assertEquals(expected = referrerLink, actual = referrer?.referrerLink)
        assertTrue(actual = referrer?.asid?.isNotEmpty() == true)
        assertEquals(expected = referrer, actual = mmpReferrerStorage.getMmpReferrer())
    }

    @Test
    fun `GIVEN feature flag enabled AND no install referrer WHEN getting referrer THEN returns null`() = testScope.runTest {
        isMmpEnabled.setEnabled(isEnabled = true)
        fakeGetInstallReferrer.installReferrer = null

        val referrer = getMmpReferrer()

        assertNull(actual = referrer)
    }

    @Test
    fun `GIVEN feature flag disabled AND no referrer stored locally WHEN getting referrer THEN returns null`() = testScope.runTest {
        isMmpEnabled.setEnabled(isEnabled = false)

        val referrer = getMmpReferrer()

        assertNull(actual = referrer)
    }

    @Test
    fun `GIVEN feature flag enabled AND referrer is stored locally WHEN getting referrer THEN return referrer from local data source`() = testScope.runTest {
        isMmpEnabled.setEnabled(isEnabled = true)
        val expectedMmpReferrer = TestMmpReferrer.create()
        mmpReferrerStorage.updateMmpReferrer { expectedMmpReferrer }

        val referrer = getMmpReferrer()

        assertEquals(expected = expectedMmpReferrer, actual = referrer)
    }

    @Test
    fun `GIVEN feature flag disabled AND referrer is stored locally WHEN getting referrer THEN returns null`() = testScope.runTest {
        isMmpEnabled.setEnabled(isEnabled = false)
        mmpReferrerStorage.updateMmpReferrer { TestMmpReferrer.create() }

        val referrer = getMmpReferrer()

        assertNull(actual = referrer)
    }

}
