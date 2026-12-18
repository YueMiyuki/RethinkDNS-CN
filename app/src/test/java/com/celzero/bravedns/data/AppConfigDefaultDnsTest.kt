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
package com.celzero.bravedns.data

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.celzero.bravedns.database.AppDatabase
import com.celzero.bravedns.database.DoHEndpointRepository
import com.celzero.bravedns.database.DoTEndpointRepository
import com.celzero.bravedns.database.RethinkDnsEndpointRepository
import com.celzero.bravedns.service.PersistentState
import com.celzero.bravedns.shadows.LenientResourcesShadow
import com.celzero.bravedns.util.Constants
import com.celzero.bravedns.util.Logger
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Runs the first-start dns selection against the pre-packaged database and real preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [28],
    application = Application::class,
    shadows = [LenientResourcesShadow::class],
)
class AppConfigDefaultDnsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    private lateinit var db: AppDatabase
    private lateinit var state: PersistentState
    private lateinit var appConfig: AppConfig

    @Before
    fun setUp() {
        // the logger reads its settings through koin, which these tests do not start
        mockkObject(Logger)
        every { Logger.w(any(), any(), any()) } just Runs

        prefs.edit(commit = true) { clear() }
        val dbFile = context.getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()
        // assets are not packaged into unit tests, so copy the file room would have copied
        File("src/main/assets/database/rethink_v31.db").copyTo(dbFile, overwrite = true)
        db = AppDatabase.restoreProbeBuilder(context, DB_NAME)

        state = PersistentState(context)
        appConfig =
            AppConfig(
                context,
                RethinkDnsEndpointRepository(db.rethinkEndpointDao()),
                mockk(relaxed = true),
                DoHEndpointRepository(db.dohEndpointsDAO()),
                mockk(relaxed = true),
                mockk(relaxed = true),
                DoTEndpointRepository(db.dotEndpointDao()),
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
                state,
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
            )
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(DB_NAME)
        unmockkAll()
    }

    @Test
    fun `fresh install switches from rethink dns to aliyun dot`() {
        // what upstream ships with, and what the vpn would use if nothing was selected here
        assertEquals("RDNS Default", io { appConfig.getRemoteRethinkEndpoint() }?.name)

        io { appConfig.selectDefaultDnsIfUnset() }

        assertEquals(AppConfig.DnsType.DOT, appConfig.getDnsType())
        assertEquals(Constants.ALIDNS_DOT_URL, io { appConfig.getDOTDetails() }?.url)
        assertNull(io { appConfig.getRemoteRethinkEndpoint() })
        assertEquals("Aliyun,${Constants.ALIDNS_DOT_URL}", state.connectedDnsName)
    }

    @Test
    fun `saved rethink dns choice is kept`() {
        prefs.edit(commit = true) {
            putInt(PersistentState.DNS_TYPE, AppConfig.DnsType.RETHINK_REMOTE.type)
        }

        io { appConfig.selectDefaultDnsIfUnset() }

        assertEquals(AppConfig.DnsType.RETHINK_REMOTE, appConfig.getDnsType())
        assertEquals("RDNS Default", io { appConfig.getRemoteRethinkEndpoint() }?.name)
        assertNull(io { appConfig.getDOTDetails() })
    }

    @Test
    fun `dns chosen after the first start is kept`() {
        io { appConfig.selectDefaultDnsIfUnset() }
        val quad9 = io { db.dohEndpointsDAO().getAll() }.first { it.dohName == "Quad9 Secure" }
        quad9.isSelected = true
        io { appConfig.handleDoHChanges(quad9) }

        io { appConfig.selectDefaultDnsIfUnset() }

        assertEquals(AppConfig.DnsType.DOH, appConfig.getDnsType())
        assertEquals("Quad9 Secure", io { appConfig.getDOHDetails() }?.dohName)
        assertNull(io { appConfig.getDOTDetails() })
    }

    @Test
    fun `dns is left unchanged when aliyun dot is missing`() {
        io {
            val dao = db.dotEndpointDao()
            dao.getAll().filter { it.url == Constants.ALIDNS_DOT_URL }.forEach { dao.delete(it) }
        }

        io { appConfig.selectDefaultDnsIfUnset() }

        assertFalse(state.isDnsTypeSet())
        assertEquals(AppConfig.DnsType.RETHINK_REMOTE, appConfig.getDnsType())
        assertEquals("RDNS Default", io { appConfig.getRemoteRethinkEndpoint() }?.name)
    }

    // room rejects queries on the main thread, which is where robolectric runs tests
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private companion object {
        const val DB_NAME = "default-dns-selection-test.db"
    }
}
