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

package com.protonvpn.app.mmp.events.usecases

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.protonvpn.android.db.AppDatabase
import com.protonvpn.android.db.AppDatabase.Companion.buildDatabase
import com.protonvpn.android.mmp.events.data.MmpEventsDao
import com.protonvpn.android.mmp.events.usecases.PurgeOldMmpEvents
import com.protonvpn.app.mmp.events.data.TestMmpEventEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PurgeOldMmpEventsTests {

    private lateinit var appDatabase: AppDatabase

    private lateinit var mmpEventsDao: MmpEventsDao

    private lateinit var testScope: TestScope

    private lateinit var purgeOldMmpEvents: PurgeOldMmpEvents

    @Before
    fun setup() {
        val testDispatcher = UnconfinedTestDispatcher()

        appDatabase = Room.inMemoryDatabaseBuilder(
            context = InstrumentationRegistry.getInstrumentation().targetContext,
            klass = AppDatabase::class.java,
        )
            .setQueryExecutor(executor = testDispatcher.asExecutor())
            .setTransactionExecutor(executor = testDispatcher.asExecutor())
            .buildDatabase()

        mmpEventsDao = appDatabase.mmpEventsDao()

        testScope = TestScope(context = testDispatcher)

        purgeOldMmpEvents = PurgeOldMmpEvents(
            mmpEventsDao = mmpEventsDao,
            now = testScope::currentTime,
        )
    }

    @After
    fun tearDown() {
        appDatabase.close()
    }

    @Test
    fun `GIVEN only fresh events WHEN purging THEN nothing is deleted`() = testScope.runTest {
        advanceTimeBy(delayTimeMillis = 40.days.inWholeMilliseconds)
        val freshEntity = TestMmpEventEntity.create(id = 1, timestamp = currentTime)
        mmpEventsDao.insert(entity = freshEntity)

        purgeOldMmpEvents()

        assertEquals(expected = listOf(freshEntity), actual = mmpEventsDao.getAll())
    }

    @Test
    fun `GIVEN only stale events WHEN purging THEN all are deleted`() = testScope.runTest {
        advanceTimeBy(delayTimeMillis = 40.days.inWholeMilliseconds)
        val staleEntity = TestMmpEventEntity.create(id = 1, timestamp = currentTime - 31.days.inWholeMilliseconds)
        mmpEventsDao.insert(entity = staleEntity)

        purgeOldMmpEvents()

        assertTrue(actual = mmpEventsDao.getAll().isEmpty())
    }

    @Test
    fun `GIVEN mixed stale and fresh events WHEN purging THEN only stale ones are deleted`() = testScope.runTest {
        advanceTimeBy(delayTimeMillis = 40.days.inWholeMilliseconds)
        val staleEntity = TestMmpEventEntity.create(id = 1, timestamp = currentTime - 31.days.inWholeMilliseconds)
        val freshEntity = TestMmpEventEntity.create(id = 2, timestamp = currentTime - 1.days.inWholeMilliseconds)
        mmpEventsDao.insert(entity = staleEntity)
        mmpEventsDao.insert(entity = freshEntity)

        purgeOldMmpEvents()

        assertEquals(expected = listOf(freshEntity), actual = mmpEventsDao.getAll())
    }

}
