/*
  * This file is part of HyperCeiler.

  * HyperCeiler is free software: you can redistribute it and/or modify
  * it under the terms of the GNU Affero General Public License as
  * published by the Free Software Foundation, either version 3 of the
  * License.

  * This program is distributed in the hope that it will be useful,
  * but WITHOUT ANY WARRANTY; without even the implied warranty of
  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  * GNU Affero General Public License for more details.

  * You should have received a copy of the GNU Affero General Public License
  * along with this program.  If not, see <https://www.gnu.org/licenses/>.

  * Copyright (C) 2023-2026 HyperCeiler Contributions
*/
package com.sevtinge.hyperceiler.libhook.rules.tsmclient

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.os.Bundle
import android.widget.Toast
import com.sevtinge.hyperceiler.libhook.R
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.java.Fields
import io.github.lingqiqi5211.ezhooktool.xposed.EzXposed
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.afterHookMethod
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.beforeHookMethod
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass


object AutoNfc : BaseHook() {
    @Volatile
    private var enabledByHook: Boolean = false
    private var activeActivities: Int = 0
    private var enableJob: Job? = null

    @SuppressLint("SuspiciousIndentation")
    override fun init() {
        registerHotReloadCleanup {
            enableJob?.cancel()
            enableJob = null
        }

        Activity::class.java.afterHookMethod("onCreate", Bundle::class.java) { param ->
            activeActivities++
            if (activeActivities == 1) {
                createHook(param)
            }
        }

        Activity::class.java.beforeHookMethod("onDestroy") { _ ->
            activeActivities = (activeActivities - 1).coerceAtLeast(0)
            if (activeActivities == 0 && enabledByHook) {
                destroyHook()
            }
        }

        setResReplacement(
            "com.miui.tsmclient",
            "string",
            "nfc_off_hint",
            R.string.tsmclient_nfc_turning_on
        )
        setResReplacement(
            "com.miui.tsmclient",
            "string",
            "immediately_open",
            R.string.tsmclient_nfc_turn_on_manually
        )
    }

    private fun createHook(param: HookParam) {
        EzXposed.initAppContext()
        val nfcAdapter = NfcAdapter.getDefaultAdapter(EzXposed.appContext) ?: return
        if (nfcAdapter.isEnabled) {
            enabledByHook = false
            return
        }
        HiddenApiBypass.invoke(NfcAdapter::class.java, nfcAdapter, "enable")
        enabledByHook = true
        val activity = param.thisObject as Activity
        if (activity.javaClass.name != "com.miui.tsmclient.ui.quick.DoubleClickActivity") return
        enableJob?.cancel()
        enableJob = MainScope().launch {
            waitNFCEnable(EzXposed.appContext, nfcAdapter)
            val targetClass = param.thisObject.javaClass
            Fields.find(targetClass).filterByType(Boolean::class.java).toList().last()
                .setBoolean(param.thisObject, false)
            val ctaHelperClazz = findClass("com.miui.tsmclient.entity.CTAHelper")
            Fields.find(targetClass).filterByType(ctaHelperClazz).first()
                .get(param.thisObject)!!.callMethod("check")
        }
    }

    private fun destroyHook() {
        enabledByHook = false
        val nfcAdapter = NfcAdapter.getDefaultAdapter(EzXposed.appContext) ?: return
        HiddenApiBypass.invoke(NfcAdapter::class.java, nfcAdapter, "disable")
    }

    private suspend fun waitNFCEnable(context: Context, nfcAdapter: NfcAdapter) {
        for (i in 0 until 15) {
            if (nfcAdapter.isEnabled) return
            delay(300)
        }
        if (!nfcAdapter.isEnabled) {
            val modRes = AppsTool.getModuleRes(context)
            Toast.makeText(context, modRes.getString(R.string.tsmclient_nfc_turn_on_failed), Toast.LENGTH_SHORT).show()
        }
    }
}
