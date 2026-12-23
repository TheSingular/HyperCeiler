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
package com.sevtinge.hyperceiler.libhook.rules.home.title

import android.util.TypedValue
import android.widget.TextView
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.appbase.mihome.HomeBaseHookNew
import com.sevtinge.hyperceiler.libhook.appbase.mihome.Version
import io.github.lingqiqi5211.ezhooktool.core.callStaticMethod
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.core.java.Constructors
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook

class TitleFontSize : HomeBaseHookNew() {

    private fun initModern(deviceConfigClassName: String, titleTextViewClassName: String) {
        val desktopSp = PrefsBridge.getInt("home_title_font_size", 12).toFloat()
        val drawerSp = PrefsBridge.getInt("home_drawer_title_font_size", 12).toFloat()
        if (desktopSp == 12f && drawerSp == 12f) {
            XposedLog.d(TAG, "No need to be hooked")
            return
        }

        val deviceConfigClass =
            findClassIfExists(deviceConfigClassName)?.takeIf {
                it.findMethodOrNull { name("getIconTitleTextSize") } != null
            } ?: findClassIfExists(DEVICE_CONFIG_OLD)?.takeIf {
                it.findMethodOrNull { name("getIconTitleTextSize") } != null
            } ?: error("getIconTitleTextSize not found on $deviceConfigClassName or $DEVICE_CONFIG_OLD")

        val defaultSizePx by lazy { // 必须在 hooker 内被 call，DeviceConfig 依赖 Context
            deviceConfigClass.callStaticMethod("getIconTitleTextSize") as Float
        }

        val appIconClass =
            findClass("com.miui.home.launcher.AppIcon", lpparam.classLoader) // 抽屉

        findClass("com.miui.home.launcher.ShortcutIcon").findMethod {
            name("onMeasure")
        }.createHook {
            before {
                (it.thisObject as TextView).setTextSize(0, defaultSizePx)
            }
            after {
                with(it.thisObject as TextView) {
                    textSize = if (appIconClass.isInstance(this)) drawerSp else desktopSp
                }
            }
        }

        if (desktopSp == 12f) return
        // 文件夹标题
        runCatching {
            val titleTextViewClass =
                findClassIfExists(titleTextViewClassName)
                    ?: findClassIfExists("com.miui.home.launcher.TitleTextView")
                    ?: return@runCatching
            titleTextViewClass.findMethodOrNull {
                findOnlyClass()
                name("updateSizeOnIconSizeChanged")
            }?.createHook {
                replace {
                    (it.thisObject as TextView).textSize = desktopSp
                    null
                }
            }

            Constructors.find(titleTextViewClass)
                .toList().createAfterHooks {
                    (it.thisObject as TextView).textSize = desktopSp
                }
        }.onFailure {
            XposedLog.e(TAG, lpparam.packageName, "TitleFontSize failed", it)
        }
    }

    @Version(isPad = false, min = 600000000)
    private fun initForNewHome() {
        runCatching {
            initModern(DEVICE_CONFIG_NEW, "com.miui.home.icon.TitleTextView")
        }.onFailure {
            initForHomeLower9777()
        }
    }

    override fun initBase() {
        runCatching {
            initModern(DEVICE_CONFIG_OLD, "com.miui.home.launcher.TitleTextView")
        }.onFailure {
            initForHomeLower9777()
        }
    }

    private fun initForHomeLower9777() {
        if (PrefsBridge.getInt("home_title_font_size", 12) == 12) return

        findClassIfExists("com.miui.home.launcher.common.Utilities")
            ?.findMethodOrNull {
                name("adaptTitleStyleToWallpaper")
            }?.createAfterHook { param ->
                val mTitle = param.args[1] as? TextView
                if (mTitle != null && mTitle.id == mTitle.resources.getIdentifier("icon_title", "id", "com.miui.home")) {
                    mTitle.setTextSize(
                        TypedValue.COMPLEX_UNIT_SP,
                        PrefsBridge.getInt("home_title_font_size", 12).toFloat()
                    )
                }
            }
    }
}
