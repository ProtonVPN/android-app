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

package com.protonvpn.android.telemetry.experiments

import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.enums.enumEntries

/**
 * Deterministically assigns an installation to one of Enum experiment variants.
 *
 * The installation ID is salted with measurement group, so each experiment splits installations
 * independently of other experiments.
 */
inline fun <reified T : Enum<T>> experimentVariant(installationId: String, measurementGroup: String): T {
    val entries = enumEntries<T>()
    return entries[assignExperimentVariant(measurementGroup, installationId, entries.size)]
}

/**
 * Deterministically assigns an installation to one of [variantCount] experiment variants.
 *
 * The installation ID is salted with [experimentId] (use the experiment's measurement group), so each
 * experiment splits installations independently of other experiments.
 *
 * Uses SHA-256, the input is short, the cost is negligible.
 *
 * @return variant index in 0 until [variantCount].
 */
fun assignExperimentVariant(experimentId: String, installationId: String, variantCount: Int): Int {
    require(variantCount > 0) { "variantCount must be positive" }
    val digest = MessageDigest.getInstance("SHA-256").digest("$experimentId:$installationId".encodeToByteArray())
    val hash = ByteBuffer.wrap(digest).long // First 8 bytes.
    return Math.floorMod(hash, variantCount.toLong()).toInt()
}
