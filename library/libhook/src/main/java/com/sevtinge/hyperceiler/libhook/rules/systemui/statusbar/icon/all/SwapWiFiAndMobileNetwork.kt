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
package com.sevtinge.hyperceiler.libhook.rules.systemui.statusbar.icon.all

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.beforeHookConstructor
import io.github.lingqiqi5211.ezhooktool.core.loadClass

object SwapWiFiAndMobileNetwork : BaseHook() {
    val mSignalIcons by lazy {
        arrayOf("hotspot", "slave_wifi", "wifi", "demo_wifi", "no_sim", "mobile", "demo_mobile", "airplane")
    }

    override fun init() {
        val statusBarIconListClass =
            loadClass("com.android.systemui.statusbar.phone.ui.StatusBarIconList")

        statusBarIconListClass
            .beforeHookConstructor(Array<String>::class.java) { param ->
                val isRightController =
                    "StatusBarIconList" == param.thisObject.javaClass.simpleName
                val slots = param.args[0] as? Array<*> ?: return@beforeHookConstructor
                val allStatusIcons: ArrayList<Any?> = ArrayList(slots.toList())
                if (isRightController) {
                    val mobileIdx = allStatusIcons.indexOf("mobile")
                    val wifiIdx = allStatusIcons.indexOf("demo_wifi")
                    if (mobileIdx >= 0 && wifiIdx >= 0 && mobileIdx <= wifiIdx) {
                        val removedIcons = allStatusIcons.subList(mobileIdx, wifiIdx + 1)
                        val mSignalRelatedIcons = ArrayList(listOf(*mSignalIcons))

                        removedIcons.clear()
                        val hdIdx = allStatusIcons.indexOf("hd")
                        val insertIdx = if (hdIdx >= 0) hdIdx + 1 else mobileIdx.coerceAtMost(allStatusIcons.size)
                        allStatusIcons.addAll(insertIdx, mSignalRelatedIcons)
                        param.args[0] = allStatusIcons.map { it as String }.toTypedArray()
                    }
                }
            }
    }
}
