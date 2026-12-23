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
package com.sevtinge.hyperceiler.libhook.rules.systemui.plugin.systemui

import android.content.Context
import android.content.Intent
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool.getPackageVersionCode
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.getString
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import org.json.JSONArray
import org.json.JSONObject

object FlashLightNotificationColor : BaseHook() {
    override fun init() {
        val targetClass = findClassIfExists("miui.systemui.flashlight.NotificationManager")
            ?: findClassIfExists("miui.systemui.flashlight.MiFlashlightNotificationService")
            ?: findClassIfExists("miui.systemui.flashlight.MiFlashlightManager")
            ?: return

        targetClass.findMethod { name("getExtraMiuiFocusParam") }.createHook {
            after {
                val raw = it.result as? String ?: return@after
                runCatching {
                    val root = JSONObject(raw)
                    val paramV2 = root.optJSONObject("param_v2") ?: return@runCatching
                    paramV2.optJSONObject("baseInfo")?.apply {
                        put("colorTitle", "")
                        put("colorContent", "")
                        put("colorSubContent", "")
                    }
                    paramV2.optJSONObject("bgInfo")?.apply {
                        put("colorBg", "")
                    }
                    paramV2.optJSONObject("iconTextInfo")?.apply {
                        put("colorSubContent", "")
                        put("colorSubContentDark", "")
                    }
                    it.result = root.toString()
                }
            }
        }
    }
}
