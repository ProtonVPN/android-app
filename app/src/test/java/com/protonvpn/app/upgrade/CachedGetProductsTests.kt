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

package com.protonvpn.app.upgrade

import com.protonvpn.android.ui.planupgrade.usecase.CachedGetProducts
import com.protonvpn.android.ui.planupgrade.usecase.CachedGetProducts.UserKey
import com.protonvpn.android.utils.Constants
import com.protonvpn.test.shared.createProduct
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.proton.android.payment.product.model.Product
import me.proton.core.network.domain.session.SessionId
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CachedGetProductsTests {

    private lateinit var testScope: TestScope
    private lateinit var cachedGetProducts: CachedGetProducts

    private var fetchCount = 0
    private var fetchResult: Result<List<Product>> = Result.success(listOf(createProduct("plus", Constants.CURRENT_PLUS_PLAN)))
    private var fetchGate: CompletableDeferred<Unit>? = null
    private var userKey: UserKey? = UserKey(SessionId("session1"), "free")

    @Before
    fun setup() {
        testScope = TestScope(UnconfinedTestDispatcher())
        fetchCount = 0
        fetchGate = null
        cachedGetProducts = CachedGetProducts(
            getProducts = {
                ++fetchCount
                fetchGate?.await()
                fetchResult
            },
            clock = { testScope.testScheduler.currentTime },
            currentUserKey = { userKey },
        )
    }

    @Test
    fun `calls within the cache duration fetch products once`() = testScope.runTest {
        val first = cachedGetProducts()
        advanceTimeBy(5.seconds)
        val second = cachedGetProducts()

        assertEquals(1, fetchCount)
        assertEquals(first, second)
    }

    @Test
    fun `call after the cache duration fetches products again`() = testScope.runTest {
        cachedGetProducts()
        advanceTimeBy(CachedGetProducts.CacheDuration)
        cachedGetProducts()

        assertEquals(2, fetchCount)
    }

    @Test
    fun `when user changes then products are fetched again`() = testScope.runTest {
        cachedGetProducts()
        userKey = UserKey(SessionId("session2"), "free")
        cachedGetProducts()

        assertEquals(2, fetchCount)
    }

    @Test
    fun `when user plan changes then products are fetched again`() = testScope.runTest {
        cachedGetProducts()
        userKey = UserKey(SessionId("session1"), "vpn2022")
        cachedGetProducts()

        assertEquals(2, fetchCount)
    }

    @Test
    fun `failures are not cached`() = testScope.runTest {
        val successResult = fetchResult
        fetchResult = Result.failure(IllegalStateException("failed"))
        assertTrue(cachedGetProducts().isFailure)

        fetchResult = successResult
        assertEquals(successResult, cachedGetProducts())
        assertEquals(2, fetchCount)
    }

    @Test
    fun `concurrent calls share one fetch`() = testScope.runTest {
        val gate = CompletableDeferred<Unit>()
        fetchGate = gate
        val first = async { cachedGetProducts() }
        val second = async { cachedGetProducts() }
        runCurrent()
        gate.complete(Unit)

        assertEquals(first.await(), second.await())
        assertEquals(1, fetchCount)
    }
}
