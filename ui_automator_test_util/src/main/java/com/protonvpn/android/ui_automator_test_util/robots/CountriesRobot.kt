/*
 *
 *  * Copyright (c) 2023. Proton AG
 *  *
 *  * This file is part of ProtonVPN.
 *  *
 *  * ProtonVPN is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * ProtonVPN is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with ProtonVPN.  If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.protonvpn.android.ui_automator_test_util.robots

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import com.protonvpn.android.ui_automator_test_util.data.TestConstants
import me.proton.test.fusion.Fusion.byObject
import org.junit.Assert.assertNotNull

object CountriesRobot {

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val searchResultRow = By.clickable(true).hasChild(By.res("searchResult"))
    private val searchResultList = By.scrollable(true).hasDescendant(By.res("searchResult"))

    fun clickOnSearchIcon(): CountriesRobot {
        byObject.withContentDesc("search").click()
        return this
    }

    fun searchFor(query: String): CountriesRobot {
        byObject.withResName("searchInput").typeText(query)
        return this
    }

    fun connectToFirstAvailableSearchResult(): CountriesRobot {
        waitForObjectClearingNodeCache(searchResultRow, TestConstants.TEN_SECOND_TIMEOUT)
        val availableRow = findAvailableRowScrollingDown(device.findObject(searchResultList))
        assertNotNull("Every search result is a server in maintenance.", availableRow)
        availableRow!!.click()
        return this
    }

    private fun findAvailableRowScrollingDown(resultList: UiObject2): UiObject2? {
        do {
            findVisibleAvailableRow()?.let { return it }
        } while (resultList.scroll(Direction.DOWN, 0.8f))
        return findVisibleAvailableRow()
    }

    private fun findVisibleAvailableRow(): UiObject2? =
        device.findObjects(searchResultRow).firstOrNull { row -> !row.hasObject(By.desc("in maintenance")) }
}