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
package com.sevtinge.hyperceiler.libhook.rules.home.folder

import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import kotlin.math.abs

class FolderAnimation : BaseHook() {
    companion object {
        private val sOverrideDampingResponse = ThreadLocal<FloatArray>()
        private const val FIELD_FOLDER_INFO = "val\$folderInfo"
        private const val MAX_FALLBACK_INDEX = 120
        private const val MAX_CONSECUTIVE_MISSES = 10
    }

    override fun init() { // |x-200|    50-150
        val openOverride = floatArrayOf(
            abs(PrefsBridge.getInt("home_folder_anim_1", 90).toFloat() - 200) / 100,
            PrefsBridge.getInt("home_folder_anim_2", 30).toFloat() / 100
        )
        val closeOverride = floatArrayOf(
            abs(PrefsBridge.getInt("home_folder_anim_3", 99).toFloat() - 200) / 100,
            PrefsBridge.getInt("home_folder_anim_4", 24).toFloat() / 100
        )

        val springAnimatorClass = findClassIfExists("com.miui.home.launcher.animate.SpringAnimator") ?: return
        springAnimatorClass.findMethodOrNull {
            name("setDampingResponse")
            parameterTypes(
                Float::class.javaPrimitiveType!!,
                Float::class.javaPrimitiveType!!
            )
        }?.createHook {
            before { param ->
                val override = sOverrideDampingResponse.get() ?: return@before
                param.args[0] = override[0]
                param.args[1] = override[1]
            }
        } ?: return

        hookOpenFolderRunnable(openOverride)

        findClassIfExists("com.miui.home.launcher.Launcher")?.findMethodOrNull {
            name("closeFolder")
            parameterTypes(Boolean::class.javaPrimitiveType!!)
        }?.createHook {
            before { param ->
                if (param.args[0] == true) {
                    sOverrideDampingResponse.set(closeOverride)
                }
            }
            after { param ->
                if (param.args[0] == true) {
                    sOverrideDampingResponse.remove()
                }
            }
        }
    }

    private fun hookOpenFolderRunnable(openOverride: FloatArray) {
        // Fast path: scan the known range first and stop immediately once matched.
        for (i in 47..60) {
            if (tryHookOpenFolderRunnable(i, openOverride)) {
                return
            }
        }

        // Fallback for launcher versions where the anonymous Runnable index shifted.
        var consecutiveMisses = 0
        for (i in 61..MAX_FALLBACK_INDEX) {
            val launcherClass = findClassIfExists("com.miui.home.launcher.Launcher$$i")
            if (launcherClass == null) {
                if (++consecutiveMisses >= MAX_CONSECUTIVE_MISSES) break
                continue
            }
            consecutiveMisses = 0
            if (tryHookOpenFolderRunnable(launcherClass, openOverride)) {
                return
            }
        }

        for (i in 46 downTo 1) {
            if (tryHookOpenFolderRunnable(i, openOverride)) {
                return
            }
        }
    }

    private fun tryHookOpenFolderRunnable(index: Int, openOverride: FloatArray): Boolean {
        val launcherClass = findClassIfExists("com.miui.home.launcher.Launcher$$index") ?: return false
        return tryHookOpenFolderRunnable(launcherClass, openOverride)
    }

    private fun tryHookOpenFolderRunnable(launcherClass: Class<*>, openOverride: FloatArray): Boolean {
        if (!Runnable::class.java.isAssignableFrom(launcherClass)) return false
        if (launcherClass.declaredFields.none { it.name == FIELD_FOLDER_INFO }) return false

        val runMethod = launcherClass.findMethodOrNull {
            name("run")
            filter { parameterTypes.isEmpty() }
        } ?: return false

        runMethod.createHook {
            before {
                sOverrideDampingResponse.set(openOverride)
            }
            after {
                sOverrideDampingResponse.remove()
            }
        }
        return true
    }
}
