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

package com.protonvpn.android.ui.planupgrade.usecase

import com.protonvpn.android.auth.usecase.CurrentUser
import com.protonvpn.android.di.ElapsedRealtimeClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.proton.android.payment.product.model.Product
import me.proton.android.payment.product.usecase.GetProducts
import me.proton.core.network.domain.session.SessionId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Caches the result of [GetProducts] for a short time.
 *
 * Each call to GetProducts fetches plans from the backend and queries Google Play, which is slow and expensive.
 * Several loads often happen within a moment (e.g. an offer eligibility check followed by loading the same offer,
 * or several checks on app start), they share one result.
 * The cache is invalidated when the user or their plan changes, the available products depend on both.
 */
@Singleton
class CachedGetProducts(
    private val getProducts: suspend () -> Result<List<Product>>,
    private val clock: () -> Long,
    private val currentUserKey: suspend () -> UserKey?,
) : GetProducts {

    data class UserKey(val sessionId: SessionId, val planName: String?)

    @Inject constructor(
        getProductsLazy: dagger.Lazy<GetProducts>,
        @ElapsedRealtimeClock clock: () -> Long,
        currentUser: CurrentUser,
    ) : this(
        getProducts = { getProductsLazy.get().invoke() },
        clock = clock,
        currentUserKey = { currentUser.vpnUser()?.let { UserKey(it.sessionId, it.planName) } },
    )

    private class Entry(val products: List<Product>, val userKey: UserKey?, val timestamp: Long)

    private val mutex = Mutex()
    private var cached: Entry? = null

    override suspend operator fun invoke(): Result<List<Product>> = mutex.withLock {
        val userKey = currentUserKey()
        val now = clock()
        val entry = cached
        if (entry != null && entry.userKey == userKey && now - entry.timestamp < CacheDuration.inWholeMilliseconds) {
            Result.success(entry.products)
        } else {
            getProducts().onSuccess { products ->
                cached = Entry(products, userKey, clock())
            }
        }
    }

    companion object {
        val CacheDuration = 10.seconds
    }
}
