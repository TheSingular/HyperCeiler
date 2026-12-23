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

import android.content.ComponentName
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.appbase.mihome.HomeBaseHookNew
import com.sevtinge.hyperceiler.libhook.appbase.mihome.Version
import io.github.lingqiqi5211.ezhooktool.core.java.Constructors
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField

@Suppress("UNCHECKED_CAST")
object DisableHideApp : HomeBaseHookNew() {

    private val isShowFileManager by lazy {
        PrefsBridge.getBoolean("home_title_disable_hide_file")
    }

    private val isDisableHideGoogle by lazy {
        PrefsBridge.getBoolean("home_title_disable_hide_google")
    }

    private fun hookAppFilter(className: String) {
        val appFilterClass = findClassIfExists(className) ?: return
        val ctors = Constructors.find(appFilterClass).toList()
        for (ctor in ctors) {
            ctor.createHook {
                after { param ->
                    val skippedItem = (
                        runCatching { param.thisObject.getObjectField("mSkippedItems") }.getOrNull()
                            ?: runCatching { getStaticObjectField(appFilterClass, "mSkippedItems") }.getOrNull()
                        ) as? MutableSet<ComponentName> ?: return@after

                    if (isShowFileManager) {
                        skippedItem.removeIf {
                            it.packageName == "com.google.android.documentsui"
                        }
                    }

                    if (isDisableHideGoogle) {
                        skippedItem.removeIf {
                            it.packageName == "com.google.android.googlequicksearchbox" ||
                                it.packageName == "com.google.android.gms"
                        }
                    }
                }
            }
        }
    }

    @Version(isPad = false, min = 600000000)
    private fun initOS3Hook() {
        hookAppFilter("com.miui.home.model.core.AppFilter")
    }

    override fun initBase() {
        hookAppFilter("com.miui.home.launcher.AppFilter")
    }
}
