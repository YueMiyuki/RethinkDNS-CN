/*
 * Copyright 2026 RethinkDNS and its authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.celzero.bravedns.backup

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.celzero.bravedns.database.AppDatabase
import com.celzero.bravedns.database.SubscriptionStateHistory
import com.celzero.bravedns.database.SubscriptionStatus
import com.celzero.bravedns.rpnproxy.RpnProxyManager
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class RestoreAgentSubscriptionTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        mockkObject(RpnProxyManager)
        every { RpnProxyManager.deactivateRpn(any()) } just Runs
    }

    @After
    fun tearDown() {
        db.close()
        unmockkAll()
    }

    @Test
    fun `restored purchases are dropped and rpn is turned off`() = runBlocking {
        val statusDao = db.subscriptionStatusDao()
        val historyDao = db.subscriptionStateHistoryDao()
        val active = SubscriptionStatus.SubscriptionState.STATE_ACTIVE.id
        listOf("restored.monthly.subs", "restored.onetime.2yrs").forEach { product ->
            val id = statusDao.insert(SubscriptionStatus().apply {
                productId = product
                status = active
            })
            historyDao.insert(
                SubscriptionStateHistory(
                    subscriptionId = id.toInt(),
                    fromState = SubscriptionStatus.SubscriptionState.STATE_INITIAL.id,
                    toState = active
                )
            )
        }
        assertEquals(2, statusDao.getTotalCount())

        RestoreAgent.dropSubscriptionEntries(db)

        assertEquals(0, statusDao.getTotalCount())
        assertTrue(historyDao.getRecentHistory().isEmpty())
        verify(exactly = 1) { RpnProxyManager.deactivateRpn(any()) }
    }

    @Test
    fun `rpn is turned off even when the purchases cannot be dropped`() = runBlocking {
        // an unstubbed mock throws on first use, like a database that cannot be written to
        val brokenDb = mockk<AppDatabase>()

        RestoreAgent.dropSubscriptionEntries(brokenDb)

        verify(exactly = 1) { RpnProxyManager.deactivateRpn(any()) }
    }
}
