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

package com.protonvpn.android.installreferrer.usecases

import com.protonvpn.android.installreferrer.InstallReferrer

/**
 * Returns the Google Play install referrer. The value is fetched once and then cached.
 * Returns null if the referrer is not available (e.g. non-Google builds).
 */
interface GetInstallReferrer {
    suspend operator fun invoke(): InstallReferrer?
}
