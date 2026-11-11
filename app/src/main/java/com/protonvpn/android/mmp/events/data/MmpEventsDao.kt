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

package com.protonvpn.android.mmp.events.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class MmpEventsDao {

    @Delete
    abstract suspend fun delete(entity: MmpEventEntity)

    @Delete
    abstract suspend fun delete(entities: List<MmpEventEntity>)

    @Query("DELETE FROM mmpEvents")
    abstract suspend fun deleteAll()

    @Query("DELETE FROM mmpEvents WHERE timestamp < :olderThanTimestamp")
    abstract suspend fun deleteOlderThan(olderThanTimestamp: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(entity: MmpEventEntity)

    @Query("SELECT * FROM mmpEvents ORDER BY timestamp")
    abstract suspend fun getAll(): List<MmpEventEntity>

}
