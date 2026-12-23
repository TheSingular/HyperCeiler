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

import android.app.Activity
import android.view.MotionEvent
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.callStaticMethod
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHooks

object FolderBlur : BaseHook() {
    override fun init() {
        // 修复文件夹背景模糊与始终模糊壁纸冲突
        if (PrefsBridge.getBoolean("home_other_always_blur_launcher_wallpaper")) return

        val launcherClass = findClassIfExists("com.miui.home.launcher.Launcher") ?: return
        val blurUtilsClass = findClassIfExists("com.miui.home.launcher.common.BlurUtils") ?: return
        val navStubViewClass = findClassIfExists("com.miui.home.recents.NavStubView")
        val cancelShortcutMenuReasonClass =
            findClassIfExists("com.miui.home.launcher.shortcuts.CancelShortcutMenuReason")
        val applicationClass = findClassIfExists("com.miui.home.launcher.Application") ?: return

        try {
            val shouldBlurMethod =
                launcherClass.findMethodOrNull { name("isShouldWindowBlur") }
                    ?: launcherClass.findMethodOrNull { name("isShouldBlur") }
            shouldBlurMethod?.createBeforeHook {
                it.result = false
            }

            blurUtilsClass.findMethodOrNull {
                name("fastBlurWhenOpenOrCloseFolder")
                parameterTypes(launcherClass, Boolean::class.java)
            }?.createBeforeHook {
                it.result = null
            }
        } catch (e: Exception) {
            XposedLog.e(TAG, this.lpparam.packageName, e)
        }

        var isShouldBlur = false

        launcherClass.findAllMethods { name("openFolder") }
            .toList()
            .takeIf { it.isNotEmpty() }
            ?.createAfterHooks {
                val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createAfterHooks
                val isInNormalEditing = (mLauncher.callMethod("isInNormalEditing") as? Boolean) == true
                if (!isInNormalEditing) {
                    blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true)
                }
            }

        val folderStateMethod =
            launcherClass.findMethodOrNull { name("isFolderOpened") }
                ?: launcherClass.findMethodOrNull { name("isFolderShowing") }
        folderStateMethod?.createAfterHook {
            isShouldBlur = (it.result as? Boolean) == true
        }

        launcherClass.findMethodOrNull {
            name("closeFolder")
            parameterTypes(Boolean::class.java)
        }?.createAfterHook {
            isShouldBlur = false
            val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createAfterHook
            val isInNormalEditing = (mLauncher.callMethod("isInNormalEditing") as? Boolean) == true
            if (isInNormalEditing) {
                blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true, 0L)
            } else {
                blurUtilsClass.callStaticMethod("fastBlur", 0.0f, mLauncher.window, true)
            }
        }

        if (cancelShortcutMenuReasonClass != null) {
            launcherClass.findMethodOrNull {
                name("cancelShortcutMenu")
                parameterTypes(Int::class.java, cancelShortcutMenuReasonClass)
            }?.createAfterHook {
                val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createAfterHook
                if (isShouldBlur) {
                    blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true, 0L)
                }
            }
        }

        launcherClass.findMethodOrNull {
            name("onGesturePerformAppToHome")
        }?.createBeforeHook {
            val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createBeforeHook
            if (isShouldBlur) {
                blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true, 0L)
            }
        }

        fun hookKeepFolderBlur(methodName: String) {
            blurUtilsClass.findAllMethods { name(methodName) }
                .toList()
                .takeIf { it.isNotEmpty() }
                ?.createBeforeHooks {
                    val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createBeforeHooks
                    val isInEditing = (mLauncher.callMethod("isInEditing") as? Boolean) == true
                    if (isShouldBlur || isInEditing) {
                        it.result = blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true, 0L)
                    }
                }
        }

        hookKeepFolderBlur("fastBlurWhenStartOpenOrCloseApp")
        hookKeepFolderBlur("fastBlurWhenGestureAppModeStart")
        hookKeepFolderBlur("fastBlurWhenFinishOpenOrCloseApp")

        blurUtilsClass.findAllMethods { name("fastBlurWhenEnterRecents") }
            .toList()
            .takeIf { it.isNotEmpty() }
            ?.createAfterHooks {
                it.args.firstOrNull()?.callMethod("hideShortcutMenuWithoutAnim")
            }

        blurUtilsClass.findAllMethods { name("fastBlurWhenExitRecents") }
            .toList()
            .takeIf { it.isNotEmpty() }
            ?.createAfterHooks {
                val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createAfterHooks
                val isInEditing = (mLauncher.callMethod("isInEditing") as? Boolean) == true
                if (isShouldBlur || isInEditing) {
                    it.result = blurUtilsClass.callStaticMethod("fastBlur", 1.0f, mLauncher.window, true, 0L)
                }
            }

        blurUtilsClass.findAllMethods { name("fastBlurDirectly") }
            .toList()
            .takeIf { it.isNotEmpty() }
            ?.createBeforeHooks {
                val blurRatio = it.args.firstOrNull() as? Float ?: return@createBeforeHooks
                if (isShouldBlur && blurRatio == 0.0f) {
                    it.result = null
                }
            }

        navStubViewClass?.findMethodOrNull {
            name("appTouchResolution")
            parameterTypes(MotionEvent::class.java)
        }?.createBeforeHook {
            val mLauncher = applicationClass.callStaticMethod("getLauncher") as? Activity ?: return@createBeforeHook
            if (isShouldBlur) {
                blurUtilsClass.callStaticMethod("fastBlurDirectly", 1.0f, mLauncher.window)
            }
        }
    }
}
