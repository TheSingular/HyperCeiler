/*
 * This file is part of HyperCeiler.
 *
 * HyperCeiler is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2023-2026 HyperCeiler Contributions
 */
package com.sevtinge.hyperceiler.libhook.rules.systemframework.others

import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHooks
import io.github.lingqiqi5211.ezhooktool.xposed.java.Deoptimizers

/**
 * Lets apps start in the background while their Autostart permission (AppOps code 10008) is off.
 *
 * Only the places that refuse a start are overridden. The AppOps state itself is left alone:
 * Greezer reads it to build its list of apps that are exempt from freezing, so forcing it to
 * "allowed" would stop every app from being frozen.
 */
object DisableAutoStartRestriction : BaseHook() {
    private const val BROADCAST_STUB = "com.android.server.am.BroadcastQueueModernStubImpl"
    private const val AUTO_START_STUB = "com.android.server.am.AutoStartManagerServiceStubImpl"

    override fun init() {
        // Broadcasts (boot completed, alarms, ...). checkApplicationAutoStart also runs the
        // wake path check, so only its inner Autostart decision is overridden.
        hookBefore(BROADCAST_STUB, "shouldStopBroadcastDispatch") {
            it.result = true
        }
        // shouldStopBroadcastDispatch is private and only called from checkApplicationAutoStart,
        // so it may be inlined into its caller and bypass the hook.
        deoptimize(BROADCAST_STUB, "checkApplicationAutoStart")

        // Service starts and restarts.
        hookBefore(AUTO_START_STUB, "isAllowStartService") {
            it.result = true
        }
        hookBefore(AUTO_START_STUB, "canRestartServiceLocked") {
            it.result = true
        }
    }

    // Not every ROM ships all of these classes and methods, so a missing
    // target must only skip its own hook instead of aborting the rest.
    private fun hookBefore(
        className: String,
        methodName: String,
        callback: (HookParam) -> Unit
    ) {
        try {
            val clazz = findClassIfExists(className)
            if (clazz == null) {
                XposedLog.w(TAG, packageName, "Skip $className.$methodName: class not found")
                return
            }

            val methods = clazz.findAllMethods { name(methodName) }
            if (methods.isEmpty()) {
                XposedLog.w(TAG, packageName, "Skip $className.$methodName: method not found")
                return
            }
            methods.createBeforeHooks(callback = callback)
        } catch (t: Throwable) {
            XposedLog.e(TAG, packageName, "Hook Failed in $className.$methodName: ", t)
        }
    }

    private fun deoptimize(className: String, methodName: String) {
        try {
            findClassIfExists(className)
                ?.findAllMethods { name(methodName) }
                ?.forEach { Deoptimizers.deoptimize(it) }
        } catch (t: Throwable) {
            XposedLog.w(TAG, packageName, "Failed to deoptimize $className.$methodName: ", t)
        }
    }
}
