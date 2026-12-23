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
package com.sevtinge.hyperceiler.libhook.rules.home

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.core.java.Methods
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldOrNullAs

class MaxFreeForm : BaseHook() {
    override fun init() {
        // CanTaskEnterSmallWindow
        val clazzRecentsAndFSGestureUtils =
            findClassIfExists("com.miui.home.launcher.RecentsAndFSGestureUtils")
        val clazzSmallWindowStateHelper =
            findClassIfExists("com.miui.home.smallwindow.SmallWindowStateHelper")

        if (clazzRecentsAndFSGestureUtils != null) {
            clazzRecentsAndFSGestureUtils.findAllMethods { name("canTaskEnterSmallWindow") }
                .toList().takeIf { it.isNotEmpty() }?.createHooks {
                    returnConstant(true)
                }

            // CanTaskEnterMiniSmallWindow
            if (clazzSmallWindowStateHelper != null) {
                clazzRecentsAndFSGestureUtils.findAllMethods { name("canTaskEnterMiniSmallWindow") }
                    .toList().takeIf { it.isNotEmpty() }?.createHooks {
                        before {
                            val instance = Methods.callStaticMethod(clazzSmallWindowStateHelper, "getInstance")
                                ?: return@before
                            it.result = Methods.callMethod(instance, "canEnterMiniSmallWindow") as? Boolean ?: false
                        }
                    }
            }
        }

        // StartSmallWindow
        findClassIfExists("com.miui.home.smallwindow.SmallWindowStateHelperUseManager")
            ?.findMethodOrNull { name("canEnterMiniSmallWindow") }
            ?.createHook {
                before {
                    it.result =
                        it.thisObject.getObjectFieldOrNullAs<Set<*>>("mMiniSmallWindowInfoSet")?.isEmpty() == true
                }
            }

        findClassIfExists("miui.app.MiuiFreeFormManager")
            ?.findAllMethods { name("getAllFreeFormStackInfosOnDisplay") }
            ?.toList()?.takeIf { it.isNotEmpty() }?.createHooks {
                before { param ->
                    if (Throwable().stackTrace.any {
                            it.className == "android.util.MiuiMultiWindowUtils" && it.methodName == "startSmallFreeform"
                        }) {
                        param.result = null
                    }
                }
            }

        findClassIfExists("android.util.MiuiMultiWindowUtils")
            ?.findAllMethods { name("hasSmallFreeform") }
            ?.toList()?.takeIf { it.isNotEmpty() }?.createHooks {
                before { param ->
                    if (Throwable().stackTrace.any {
                            it.className == "android.util.MiuiMultiWindowUtils" && it.methodName == "startSmallFreeform"
                        }) {
                        param.result = false
                    }
                }
            }
    }
}
