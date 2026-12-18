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
package com.celzero.bravedns.database

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Opens the pre-packaged database the way the app does and checks the dns defaults. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DefaultDnsEndpointsTest {

    private lateinit var dbFile: File
    private val db by lazy { AppDatabase.restoreProbeBuilder(context(), DB_NAME) }

    @Before
    fun setUp() {
        dbFile = context().getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()
        // assets are not packaged into unit tests, so copy the file room would have copied
        File("src/main/assets/database/rethink_v31.db").copyTo(dbFile, overwrite = true)
    }

    @After
    fun tearDown() {
        db.close()
        context().deleteDatabase(DB_NAME)
    }

    @Test
    fun `aliyun and dnspod are default doh endpoints`() {
        val urls = defaults(read { it.dohEndpointsDAO().getAll() }, { it.isCustom }) {
            it.dohName to it.dohURL
        }

        assertEquals("https://dns.alidns.com/dns-query", urls["Aliyun"])
        assertEquals("https://doh.pub/dns-query", urls["DNSPod"])
    }

    @Test
    fun `aliyun and dnspod are default dot endpoints`() {
        val urls = defaults(read { it.dotEndpointDao().getAll() }, { it.isCustom }) {
            it.name to it.url
        }

        assertEquals("tls://dns.alidns.com", urls["Aliyun"])
        assertEquals("tls://dot.pub", urls["DNSPod"])
    }

    @Test
    fun `aliyun and dnspod are default dns53 endpoints`() {
        val ips = defaults(read { it.dnsProxyEndpointDAO().getAll() }, { it.isCustom }) {
            it.proxyName to "${it.proxyIP}:${it.proxyPort}"
        }

        assertEquals("223.5.5.5,223.6.6.6:53", ips["Aliyun"])
        assertEquals("119.29.29.29,182.254.116.116:53", ips["DNSPod"])
    }

    @Test
    fun `reopening the database adds no duplicates`() {
        val first = AppDatabase.restoreProbeBuilder(context(), DB_NAME)
        runBlocking(Dispatchers.IO) { first.dohEndpointsDAO().getAll() }
        first.close()

        assertEquals(1, read { it.dohEndpointsDAO().getAll() }.count { it.dohName == "DNSPod" })
        assertEquals(1, read { it.dotEndpointDao().getAll() }.count { it.name == "DNSPod" })
        assertEquals(
            1,
            read { it.dnsProxyEndpointDAO().getAll() }.count { it.proxyName == "DNSPod" }
        )
    }

    @Test
    fun `selected and custom endpoints are kept`() {
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("UPDATE DoHEndpoint SET isSelected = 1 WHERE dohName = 'Quad9 Secure'")
            it.execSQL(
                "INSERT INTO DoTEndpoint(name, url, desc, isSelected, isCustom, isSecure, " +
                    "latency, modifiedDataTime) VALUES('Mine', 'tls://dns.example', '', 0, 1, 1, 0, 0)"
            )
        }

        val selected = read { it.dohEndpointsDAO().getAll() }.filter { it.isSelected }
        assertEquals(listOf("Quad9 Secure"), selected.map { it.dohName })
        assertTrue(read { it.dotEndpointDao().getAll() }.any { it.name == "Mine" && it.isCustom })
    }

    @Test
    fun `an endpoint that cannot be added does not keep the others out`() {
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL(
                "CREATE TRIGGER reject_aliyun_dot BEFORE INSERT ON DoTEndpoint " +
                    "WHEN NEW.url = 'tls://dns.alidns.com' " +
                    "BEGIN SELECT RAISE(ABORT, 'rejected by the test'); END"
            )
        }

        val dot = read { it.dotEndpointDao().getAll() }.map { it.name }
        assertFalse(dot.contains("Aliyun"))
        // the entries after the rejected one are still added
        assertTrue(dot.contains("DNSPod"))
        assertTrue(read { it.dnsProxyEndpointDAO().getAll() }.any { it.proxyName == "Aliyun" })
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    // room rejects reads on the main thread, which is where robolectric runs tests
    private fun <T> read(query: (AppDatabase) -> T): T = runBlocking(Dispatchers.IO) { query(db) }

    private fun <T> defaults(
        endpoints: List<T>,
        isCustom: (T) -> Boolean,
        toPair: (T) -> Pair<String, String>,
    ): Map<String, String> = endpoints.filterNot(isCustom).associate(toPair)

    private companion object {
        const val DB_NAME = "default-dns-test.db"
    }
}
