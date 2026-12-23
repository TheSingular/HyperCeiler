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
package com.sevtinge.hyperceiler.libhook.rules.systemui.controlcenter

import android.os.Handler
import android.os.Looper
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getBooleanField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getBooleanFieldOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldOrNull
import java.util.concurrent.ConcurrentHashMap


object AutoDismissExpandedPopupsHook : BaseHook() {

    private val showTime by lazy {
        PrefsBridge.getInt("system_ui_control_center_expand_notification_show_time", 45) * 100L
    }
    private val mHeadsUpEntryPhoneClass by lazy {
        loadClass($$"com.android.systemui.statusbar.phone.HeadsUpManagerPhone$HeadsUpEntryPhone")
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val pendingDismissRunnables = ConcurrentHashMap<Any, Runnable>()

    private fun cancelPendingDismiss(key: Any) {
        pendingDismissRunnables.remove(key)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun scheduleDismiss(key: Any, removeRunnable: Runnable, delayMs: Long) {
        lateinit var task: Runnable
        task = Runnable {
            pendingDismissRunnables.remove(key, task)
            removeRunnable.run()
        }
        pendingDismissRunnables.put(key, task)?.let { mainHandler.removeCallbacks(it) }
        mainHandler.postDelayed(task, delayMs)
    }

    override fun init() {
        mHeadsUpEntryPhoneClass.findMethod { name("updateEntry") }.createAfterHook {
            val headsUpEntry = it.thisObject
            val expanded =
                headsUpEntry.getBooleanFieldOrNull("mExpanded") ?:
                headsUpEntry.getBooleanFieldOrNull("expanded") ?: return@createAfterHook
            val remoteInputActive =
                headsUpEntry.getBooleanFieldOrNull("mRemoteInputActive") ?:
                headsUpEntry.getBooleanFieldOrNull("remoteInputActive") ?: return@createAfterHook
            val mEntry = headsUpEntry.getObjectField("mEntry") ?: return@createAfterHook
            val entryKey = mEntry.getObjectFieldOrNull("mKey") ?: headsUpEntry
            val rowPinned = mEntry.callMethod("isRowPinned") as? Boolean ?: return@createAfterHook

            if (expanded && rowPinned && !remoteInputActive) {
                val mRemoveAlertRunnable = (
                    headsUpEntry.getObjectFieldOrNull("mRemoveRunnable") ?:
                    headsUpEntry.getObjectFieldOrNull("mRemoveAlertRunnable")
                ) as? Runnable ?: return@createAfterHook
                val extended = headsUpEntry.getBooleanFieldOrNull("extended") ?: false

                // Android 15 开始没有 Handler
                scheduleDismiss(entryKey, mRemoveAlertRunnable, if (extended) 10000L else showTime)
            } else {
                cancelPendingDismiss(entryKey)
            }
        }

        loadClass("com.android.systemui.statusbar.phone.StatusBarNotificationPresenter").findAllMethods { name("onExpandClicked") }.createHooks {
            after {
                val expanded = it.args[1] as? Boolean ?: return@after
                val notificationEntry = it.args[0] ?: return@after
                val entryKey = notificationEntry.getObjectFieldOrNull("mKey")
                val mKeyguardStateController = it.thisObject.getObjectField("mKeyguardStateController") ?: return@after
                val mShowing = mKeyguardStateController.getBooleanField("mShowing")

                if (expanded && !mShowing) {
                    val headsUpManagerPhone =
                        it.thisObject.getObjectField("mHeadsUpManager") ?: return@after
                    val headsUpEntry = headsUpManagerPhone.callMethod("getHeadsUpEntry", entryKey)

                    if (headsUpEntry != null) {
                        val isRowPinned = notificationEntry.callMethod("isRowPinned") as? Boolean ?: false
                        if (isRowPinned) {
                            val mRemoveAlertRunnable = (
                                headsUpEntry.getObjectFieldOrNull("mRemoveRunnable") ?:
                                headsUpEntry.getObjectFieldOrNull("mRemoveAlertRunnable")
                            ) as? Runnable ?: return@after

                            // Android 15 开始没有 Handler
                            scheduleDismiss(entryKey ?: headsUpEntry, mRemoveAlertRunnable, showTime)
                        }
                    }
                } else if (!expanded && entryKey != null) {
                    cancelPendingDismiss(entryKey)
                }
            }
        }
    }
}
