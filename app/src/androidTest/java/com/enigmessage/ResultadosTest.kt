/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import android.content.Intent
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.enigmessage.ui.Principal
import org.junit.Test
import org.junit.runner.RunWith

// El escáner de QR y los selectores de imagen y fichero se abren con ActivityResult. Una versión
// vieja de androidx.fragment, la que traía biometric, rechazaba sus códigos y cerraba la app.
@RunWith(AndroidJUnit4::class)
class ResultadosTest {
    @Test
    fun seAbreOtraPantalla() {
        ActivityScenario.launch(Principal::class.java).use { e ->
            e.onActivity { a ->
                val l = a.activityResultRegistry.register("prueba", ActivityResultContracts.StartActivityForResult()) {}
                l.launch(Intent(Settings.ACTION_SETTINGS))
                l.unregister()
            }
        }
    }
}
