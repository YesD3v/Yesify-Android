// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun comparesDatedVersions() {
        assertTrue(Updater.isNewer("v2026.11.28", "2026.11.27"))
        assertTrue(Updater.isNewer("2026.11.27.2", "2026.11.27"))
        assertTrue(Updater.isNewer("2026.12.1", "2026.11.30"))
        assertTrue(Updater.isNewer("2026.11.27", "0.1.0"))
        assertFalse(Updater.isNewer("2026.11.27", "2026.11.27"))
        assertFalse(Updater.isNewer("v2026.11.26", "2026.11.27"))
        assertFalse(Updater.isNewer("2026.11.27", "2026.11.27.2"))
    }
}
