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

package com.protonvpn.app.di

import com.protonvpn.android.installreferrer.InstallReferrerModule
import com.protonvpn.android.installreferrer.usecases.InstallReferrerClientFactory
import com.protonvpn.app.installreferrer.FakeInstallReferrerClient
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [InstallReferrerModule::class])
object TestInstallReferrerModule {

    @Provides
    @Singleton
    fun provideFakeInstallReferrerClient() = FakeInstallReferrerClient()

    @Provides
    fun provideInstallReferrerClientFactory(fake: FakeInstallReferrerClient) =
        InstallReferrerClientFactory { fake }
}
