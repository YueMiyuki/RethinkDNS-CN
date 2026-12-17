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
package com.celzero.bravedns.service

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.celzero.bravedns.shadows.LenientResourcesShadow
import com.celzero.bravedns.util.Constants
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [28],
    application = Application::class,
    shadows = [LenientResourcesShadow::class],
)
class PersistentStateDnsMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() {
        prefs.edit(commit = true) { clear() }
    }

    @Test
    fun `fresh install uses alidns as the bootstrap dns`() {
        assertEquals(Constants.ALIDNS_DOH_URL, PersistentState(context).defaultDnsUrl)
    }

    @Test
    fun `saved zero endpoint is replaced with alidns`() {
        prefs.edit(commit = true) {
            putString(PersistentState.DEFAULT_DNS_SERVER, Constants.BLOCK_FREE_DNS_ZERO)
            putString(BLOCK_FREE_DNS_KEY, "DOH::${Constants.BLOCK_FREE_DNS_ZERO}")
        }

        val state = PersistentState(context)

        assertEquals(Constants.ALIDNS_DOH_URL, state.defaultDnsUrl)
        assertEquals("DOH::${Constants.ALIDNS_DOH_URL}", state.blockFreeDns)
    }

    @Test
    fun `other saved choices are kept`() {
        val quad9 = "https://dns.quad9.net/dns-query"
        prefs.edit(commit = true) {
            putString(PersistentState.DEFAULT_DNS_SERVER, quad9)
            putString(BLOCK_FREE_DNS_KEY, "DOH::$quad9")
        }

        val state = PersistentState(context)

        assertEquals(quad9, state.defaultDnsUrl)
        assertEquals("DOH::$quad9", state.blockFreeDns)
    }

    @Test
    fun `system dns choice is kept`() {
        prefs.edit(commit = true) { putString(PersistentState.DEFAULT_DNS_SERVER, "") }

        assertEquals("", PersistentState(context).defaultDnsUrl)
    }

    private companion object {
        const val BLOCK_FREE_DNS_KEY = "block_free_dns"
    }
}
