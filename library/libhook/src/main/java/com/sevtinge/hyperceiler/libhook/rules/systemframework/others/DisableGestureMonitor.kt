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

import android.os.HandlerThread
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHooks
import java.lang.reflect.Field

object DisableGestureMonitor : BaseHook() {
    override fun init() {
        val monitorClass = findClass("com.miui.server.input.gesture.MiuiGestureMonitor")
        monitorClass
            .findAllMethods { name("registerPointerEventListener") }
            .createBeforeHooks {
                it.result = null
            }

        // Also intercept unregisterPointerEventListener and pilferPointers:
        // MiuiGestureMonitor calls getMiuiGestureMonitorHolder(displayId) which allocates a new
        // HandlerThread("miui-gesture") + InputMonitor + dispatcher whenever the map is empty,
        // and removeMiuiGestureMonitorHolder() only disposes InputMonitor.
        runCatching {
            monitorClass
                .findAllMethods { name("unregisterPointerEventListener") }
                .createBeforeHooks {
                    it.result = null
                }
        }

        runCatching {
            monitorClass
                .findAllMethods { name("pilferPointers") }
                .createBeforeHooks {
                    it.result = null
                }
        }

        val holderClass = findClassIfExists(
            "com.miui.server.input.gesture.MiuiGestureMonitor\$MiuiGestureMonitorHolder"
        )
        if (holderClass != null) {
            val inputMonitorField = runCatching {
                holderClass.getDeclaredField("mGestureInputMonitor").apply { isAccessible = true }
            }.getOrNull()
            val dispatcherField = runCatching {
                holderClass.getDeclaredField("mGesturePointerEventDispatcher").apply { isAccessible = true }
            }.getOrNull()
            val handlerThreadField = runCatching {
                holderClass.getDeclaredField("mHandlerThread").apply { isAccessible = true }
            }.getOrNull()

            runCatching {
                holderClass
                    .findAllMethods { name("removeMiuiGestureMonitorHolder") }
                    .createAfterHooks { param ->
                        releaseHolderResources(param.thisObject, null, dispatcherField, handlerThreadField)
                    }
            }

            releaseExistingHolders(holderClass, inputMonitorField, dispatcherField, handlerThreadField)
        } else {
            releaseSingletonMonitor(monitorClass)
        }
    }

    private fun releaseSingletonMonitor(monitorClass: Class<*>) {
        val inputMonitorField = runCatching {
            monitorClass.getDeclaredField("mGestureInputMonitor").apply { isAccessible = true }
        }.getOrNull()
        val dispatcherField = runCatching {
            monitorClass.getDeclaredField("mGesturePointerEventDispatcher").apply { isAccessible = true }
        }.getOrNull()
        val handlerThreadField = runCatching {
            monitorClass.getDeclaredField("mHandlerThread").apply { isAccessible = true }
        }.getOrNull()

        runCatching {
            val singletonField = monitorClass.getDeclaredField("sMiuiGestureMonitor").apply {
                isAccessible = true
            }
            val instance = synchronized(monitorClass) {
                singletonField.get(null)
            } ?: return
            releaseHolderResources(instance, inputMonitorField, dispatcherField, handlerThreadField)
            runCatching { inputMonitorField?.set(instance, null) }
            runCatching { dispatcherField?.set(instance, null) }
        }
    }

    private fun releaseExistingHolders(
        holderClass: Class<*>,
        inputMonitorField: Field?,
        dispatcherField: Field?,
        handlerThreadField: Field?
    ) {
        runCatching {
            val mapField = holderClass.getDeclaredField("sMiuiGestureMonitorHolderMap").apply {
                isAccessible = true
            }
            val holdersToRelease = synchronized(holderClass) {
                val map = mapField.get(null) as? MutableMap<*, *> ?: return@synchronized emptyList<Any>()
                if (map.isEmpty()) return@synchronized emptyList<Any>()
                val copy = ArrayList<Any>(map.size)
                for (value in map.values) {
                    if (value != null) copy.add(value)
                }
                map.clear()
                copy
            }
            for (holder in holdersToRelease) {
                releaseHolderResources(holder, inputMonitorField, dispatcherField, handlerThreadField)
            }
        }
    }

    private fun releaseHolderResources(
        holder: Any?,
        inputMonitorField: Field?,
        dispatcherField: Field?,
        handlerThreadField: Field?
    ) {
        if (holder == null) return
        if (inputMonitorField != null) {
            runCatching {
                val monitor = inputMonitorField.get(holder)
                if (monitor != null) {
                    monitor.javaClass.getMethod("dispose").invoke(monitor)
                }
            }
        }
        if (dispatcherField != null) {
            runCatching {
                val dispatcher = dispatcherField.get(holder)
                if (dispatcher != null) {
                    dispatcher.javaClass.getMethod("dispose").invoke(dispatcher)
                }
            }
        }
        if (handlerThreadField != null) {
            runCatching {
                val thread = handlerThreadField.get(holder) as? HandlerThread
                thread?.quitSafely()
            }
        }
    }
}
