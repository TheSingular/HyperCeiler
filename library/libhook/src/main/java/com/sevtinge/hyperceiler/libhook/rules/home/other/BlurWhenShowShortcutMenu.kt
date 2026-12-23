/** This file is part of HyperCeiler.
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
package com.sevtinge.hyperceiler.libhook.rules.home.other

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.callStaticMethod
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldOrNull
import java.lang.ref.WeakReference
import kotlin.math.sqrt

object BlurWhenShowShortcutMenu : BaseHook() {

    private const val BLUR_DURATION = 200L
    private const val MAX_BLUR_RADIUS = 50f

    @Volatile
    private var isShortcutMenuLayerBlurred = false
    @Volatile
    private var targetViewRef: WeakReference<ViewGroup> = WeakReference(null)
    @Volatile
    private var dragViewRef: WeakReference<View> = WeakReference(null)
    @Volatile
    private var blurBackground = true
    @Volatile
    private var dragViewRemoveHasBooleanArg = false

    private val shortcutMenuBackgroundAlpha by lazy {
        PrefsBridge.getInt("home_other_shortcut_background_blur_custom", 200)
    }

    private val singleLayerAlpha by lazy {
        ((1.0 - sqrt(1.0 - (shortcutMenuBackgroundAlpha / 255.0))) * 255.0).toInt()
    }

    // 类引用
    private lateinit var shortcutMenuLayerClass: Class<*>
    private lateinit var shortcutMenuClass: Class<*>
    private lateinit var blurUtilsClass: Class<*>
    private lateinit var applicationClass: Class<*>
    private lateinit var utilitiesClass: Class<*>
    private lateinit var dragViewClass: Class<*>

    override fun init() {
        if (!loadClasses()) return

        dragViewRemoveHasBooleanArg =
            findMethodExactIfExists(dragViewClass, "remove", Boolean::class.javaPrimitiveType) != null

        hookShowShortcutMenu()
        hookDragEvents()
        hookDragViewRemove()
        hookShortcutMenuReset()
        hookHideShortcutMenu()
        hookFastBlurDirectly()

        if (shortcutMenuBackgroundAlpha != 255) {
            hookMenuBackground()
            hookArrowBackground()
        }
    }

    private fun loadClasses(): Boolean {
        return try {
            shortcutMenuLayerClass = findClass("com.miui.home.launcher.ShortcutMenuLayer")
            shortcutMenuClass = findClass("com.miui.home.launcher.shortcuts.ShortcutMenu")
            blurUtilsClass = findClass("com.miui.home.launcher.common.BlurUtils")
            applicationClass = findClass("com.miui.home.launcher.Application")
            utilitiesClass = findClass("com.miui.home.launcher.common.Utilities")
            dragViewClass = findClass("com.miui.home.launcher.DragView")
            true
        } catch (e: Throwable) {
            XposedLog.e(TAG, packageName, "Failed to load classes", e)
            false
        }
    }

    private fun removeDragView(view: View?) {
        if (view == null) return
        try {
            if (dragViewRemoveHasBooleanArg) {
                view.callMethod("remove", false)
            } else {
                view.callMethod("remove")
            }
        } catch (t: Throwable) {
            XposedLog.w(TAG, packageName, "Failed to remove dragView", t)
        }
    }

    private fun hookShowShortcutMenu() {
        val showMethods = shortcutMenuLayerClass.findAllMethods { name("showShortcutMenu") }.toList()
        if (showMethods.isEmpty()) return
        showMethods.createBeforeHooks { param ->
            val dragObject = param.args.firstOrNull() ?: return@createBeforeHooks
            val dragViewInfo = dragObject.callMethod("getDragInfo")
            val iconIsInFolder = (dragViewInfo?.callMethod("isInFolder") as? Boolean) == true

            val launcher = applicationClass.callStaticMethod("getLauncher") ?: return@createBeforeHooks
            val systemUiController = launcher.callMethod("getSystemUiController")
            val window = systemUiController?.getObjectField("mWindow")
            val targetBlurView = launcher.callMethod("getScreen") as? View ?: return@createBeforeHooks

            blurBackground = if (iconIsInFolder) {
                !PrefsBridge.getBoolean("home_folder_blur")
            } else {
                true
            }

            createBlurAnimation(targetBlurView, window, 0, 50).start()

            val currentDragView = dragObject.callMethod("getDragView") as? View
            dragViewRef = WeakReference(currentDragView)
            targetViewRef = WeakReference(currentDragView?.callMethod("getContent") as? ViewGroup)

            isShortcutMenuLayerBlurred = true
        }
    }

    private fun hookDragEvents() {
        shortcutMenuLayerClass.apply {
            findAllMethods { name("onDragStart") }
                .toList().takeIf { it.isNotEmpty() }?.createBeforeHooks {
                    if (isShortcutMenuLayerBlurred) {
                        targetViewRef.get()?.transitionAlpha = 0f
                    }
                }

            findAllMethods { name("onDragEnd") }
                .toList().takeIf { it.isNotEmpty() }?.createBeforeHooks {
                    if (isShortcutMenuLayerBlurred) {
                        val isLocked = (utilitiesClass.callStaticMethod("isScreenCellsLocked") as? Boolean) == true
                        val currentDragView = dragViewRef.get()
                        if (isLocked && currentDragView != null) {
                            currentDragView.animate().scaleX(1f).scaleY(1f).setDuration(BLUR_DURATION).start()
                        }
                    }
                }
        }
    }

    private fun hookDragViewRemove() {
        val removeMethods = dragViewClass.findAllMethods { name("remove") }.toList()
        if (removeMethods.isEmpty()) return
        removeMethods.createBeforeHooks {
            if (isShortcutMenuLayerBlurred) {
                it.result = null
            }
        }
    }

    private fun hookShortcutMenuReset() {
        val resetMethods = shortcutMenuClass.findAllMethods { name("reset") }.toList()
        if (resetMethods.isEmpty()) return
        resetMethods.createBeforeHooks {
            if (isShortcutMenuLayerBlurred) {
                resetBlurState()
            }
        }
    }

    private fun hookHideShortcutMenu() {
        val hideMethods = shortcutMenuLayerClass.findAllMethods { name("hideShortcutMenu") }.toList()
        if (hideMethods.isEmpty()) return
        hideMethods.createBeforeHooks { param ->
            if (!isShortcutMenuLayerBlurred) return@createBeforeHooks

            val editStateChangeReason = param.args.firstOrNull()
            val shortcutMenuLayer = param.thisObject as? FrameLayout ?: return@createBeforeHooks
            val launcher = applicationClass.callStaticMethod("getLauncher") ?: return@createBeforeHooks
            val systemUiController = launcher.callMethod("getSystemUiController")
            val window = systemUiController?.getObjectField("mWindow")
            val targetBlurView = launcher.callMethod("getScreen") as? View ?: return@createBeforeHooks

            val animator = createBlurAnimation(targetBlurView, window, 50, 0)
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    shortcutMenuLayer.background = null
                    targetViewRef.get()?.transitionAlpha = 1f
                    targetBlurView.setRenderEffect(null)
                    isShortcutMenuLayerBlurred = false

                    if (editStateChangeReason?.toString() != "drag_over_threshold") {
                        removeDragView(dragViewRef.get())
                    }
                }
            })
            animator.start()

            if (editStateChangeReason == null) {
                isShortcutMenuLayerBlurred = false
                removeDragView(dragViewRef.get())
            }
        }
    }

    private fun hookFastBlurDirectly() {
        val methods = blurUtilsClass.findAllMethods { name("fastBlurDirectly") }.toList()
        if (methods.isEmpty()) return
        methods.createBeforeHooks { param ->
            val blurRatio = param.args.firstOrNull() as? Float ?: return@createBeforeHooks
            if (isShortcutMenuLayerBlurred && blurRatio == 0f) {
                param.result = null
            }
        }
    }

    private fun hookMenuBackground() {
        val methods = shortcutMenuClass.findAllMethods { name("setMenuBg") }.toList()
        if (methods.isEmpty()) return
        methods.createAfterHooks { param ->
            if (!isShortcutMenuLayerBlurred) return@createAfterHooks

            setMenuAlpha(param.thisObject, "mAppShortcutMenu")
            setMenuAlpha(param.thisObject, "mSystemShortcutMenu")
            setMenuAlpha(param.thisObject, "mAppPersonaliseShortcutMenu")
            setMenuAlpha(param.thisObject, "mFolderShortcutMenu")
        }
    }

    private fun hookArrowBackground() {
        val methods = shortcutMenuClass.findAllMethods { name("addArrow") }.toList()
        if (methods.isEmpty()) return
        methods.createAfterHooks { param ->
            if (!isShortcutMenuLayerBlurred) return@createAfterHooks

            val arrow = param.thisObject.getObjectFieldOrNull("mArrow") as? View
            val arrowBackground = arrow?.background as? ShapeDrawable
            arrowBackground?.alpha = shortcutMenuBackgroundAlpha
        }
    }

    private fun createBlurAnimation(
        targetView: View,
        window: Any?,
        startRadius: Int,
        endRadius: Int
    ): ValueAnimator {
        val renderEffects = Array(51) { index ->
            RenderEffect.createBlurEffect(
                (index + 1).toFloat(),
                (index + 1).toFloat(),
                Shader.TileMode.MIRROR
            )
        }

        return ValueAnimator.ofInt(startRadius, endRadius).apply {
            duration = BLUR_DURATION
            addUpdateListener { animator ->
                val value = animator.animatedValue as Int
                targetView.setRenderEffect(renderEffects[value])

                if (blurBackground && !PrefsBridge.getBoolean("home_other_always_blur_launcher_wallpaper")) {
                    blurUtilsClass.callStaticMethod("fastBlurDirectly", value / MAX_BLUR_RADIUS, window)
                }
            }
        }
    }

    private fun resetBlurState() {
        isShortcutMenuLayerBlurred = false
        targetViewRef.get()?.transitionAlpha = 1f

        val launcher = applicationClass.callStaticMethod("getLauncher") ?: return
        val systemUiController = launcher.callMethod("getSystemUiController")
        val window = systemUiController?.getObjectField("mWindow")

        if (blurBackground) {
            blurUtilsClass.callStaticMethod("fastBlurDirectly", 0f, window)
        }
    }

    private fun setMenuAlpha(shortcutMenu: Any, fieldName: String) {
        try {
            val menu = shortcutMenu.getObjectFieldOrNull(fieldName) as? ViewGroup ?: return
            (menu.background as? GradientDrawable)?.alpha = singleLayerAlpha

            for (i in 0 until menu.childCount) {
                val child = menu.getChildAt(i)
                child?.background?.alpha = singleLayerAlpha
            }
        } catch (e: Exception) {
            XposedLog.e(TAG, packageName, "setMenuAlpha failed for $fieldName", e)
        }
    }
}
