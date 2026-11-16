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

package com.protonvpn.app.telemetry.experiments

import com.protonvpn.android.telemetry.experiments.assignExperimentVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.random.Random

class AssignExperimentVariantTests {

    // Fixed seed: the tests are deterministic.
    private val installationIds = Random(42).let { random ->
        List(SAMPLE_SIZE) { UUID(random.nextLong(), random.nextLong()).toString() }
    }

    @Test
    fun `assignment doesn't change between releases`() {
        // Changing the algorithm would move installations between variants of running experiments.
        val ids = listOf(
            "3f2b8c1e-7a4d-4e9b-8c2f-1d5a6b7c8e90",
            "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
            "0f1e2d3c-4b5a-4968-8778-695a4b3c2d1e",
            "9d8c7b6a-5f4e-4d3c-9b2a-1f0e9d8c7b6a",
        )
        assertEquals(listOf(0, 1, 0, 0), ids.map { assignExperimentVariant("exp-x", it, 2) })
        assertEquals(listOf(0, 1, 0, 1), ids.map { assignExperimentVariant("exp-x", it, 3) })
        assertEquals(listOf(3, 0, 1, 3), ids.map { assignExperimentVariant("exp-x", it, 5) })
    }

    @Test
    fun `variants are evenly distributed`() {
        for (variantCount in listOf(2, 3, 5)) {
            val counts = installationIds
                .groupingBy { assignExperimentVariant("experiment", it, variantCount) }
                .eachCount()
            assertEquals((0 until variantCount).toSet(), counts.keys)
            val expected = SAMPLE_SIZE.toDouble() / variantCount
            counts.values.forEach { count ->
                assertTrue("$variantCount variants: $counts", count in (expected * 0.95).toInt()..(expected * 1.05).toInt())
            }
        }
    }

    @Test
    fun `different experiments split installations independently`() {
        val sameVariant = installationIds.count {
            assignExperimentVariant("experiment1", it, 2) == assignExperimentVariant("experiment2", it, 2)
        }
        // Independent splits put about half of the installations in the same variant.
        assertTrue("$sameVariant of $SAMPLE_SIZE", sameVariant in (SAMPLE_SIZE * 0.47).toInt()..(SAMPLE_SIZE * 0.53).toInt())
    }

    @Test
    fun `single variant always returns 0`() {
        assertTrue(installationIds.take(100).all { assignExperimentVariant("experiment", it, 1) == 0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero variants is rejected`() {
        assignExperimentVariant("experiment", installationIds.first(), 0)
    }

    companion object {
        private const val SAMPLE_SIZE = 10_000
    }
}
