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
import com.celzero.bravedns.rpnproxy.RpnProxyManager.RpnState
import com.celzero.bravedns.shadows.LenientResourcesShadow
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
class PersistentStateRpnTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() {
        prefs.edit(commit = true) { clear() }
    }

    @Test
    fun `rpn is off on a fresh install`() {
        assertEquals(RpnState.DISABLED.id, PersistentState(context).rpnState)
    }

    @Test
    fun `saved rpn state is turned off on start`() {
        for (saved in listOf(RpnState.ENABLED, RpnState.PAUSED)) {
            prefs.edit(commit = true) { putInt(PersistentState.RPN_STATE, saved.id) }

            assertEquals(RpnState.DISABLED.id, PersistentState(context).rpnState)
            assertEquals(RpnState.DISABLED.id, prefs.getInt(PersistentState.RPN_STATE, -1))
        }
    }
}
