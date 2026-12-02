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

package com.protonvpn.android.installreferrer

import android.content.Context
import com.android.installreferrer.api.InstallReferrerClient
import com.protonvpn.android.installreferrer.usecases.InstallReferrerClientFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

// Separate module so that tests can replace the Google Play client with a fake.
@Module
@InstallIn(SingletonComponent::class)
object InstallReferrerModule {
    @Provides
    fun provideInstallReferrerClientFactory(
        @ApplicationContext context: Context
    ): InstallReferrerClientFactory = InstallReferrerClientFactory {
        InstallReferrerClient.newBuilder(context).build()
    }
}
