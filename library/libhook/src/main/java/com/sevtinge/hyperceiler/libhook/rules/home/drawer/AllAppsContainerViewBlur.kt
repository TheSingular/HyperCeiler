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
package com.sevtinge.hyperceiler.libhook.rules.home.drawer

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ViewSwitcher
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.Hardware.getCornerRadiusTop
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.zhenxiang.BlurFrameLayout
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.zhenxiang.model.CornersRadius
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.EzXposed
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField
import java.util.Collections
import java.util.WeakHashMap

object AllAppsContainerViewBlur : BaseHook() {
    private const val BLUR_VIEW_TAG = "hyperceiler_all_apps_blur"
    private val activeBlurViews = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<BlurFrameLayout, Boolean>())
    )

    override fun init() {
        val baseAllAppsClass =
            findClassIfExists("com.miui.home.launcher.allapps.BaseAllAppsContainerView") ?: return

        baseAllAppsClass.findAllMethods {
            filter { name == "onFinishInflate" }
        }.createHooks {
            after { hookParam ->
                val mCategoryContainer =
                    hookParam.thisObject.getObjectField("mCategoryContainer") as? ViewSwitcher ?: return@after
                val appsView = mCategoryContainer.parent as? ViewGroup ?: return@after
                val context = mCategoryContainer.context
                if (EzXposed.appContextOrNull == null) {
                    EzXposed.initAppContext(context.applicationContext ?: context)
                }

                appsView.findViewWithTag<View>(BLUR_VIEW_TAG)?.let { existing ->
                    appsView.removeView(existing)
                }

                val blur = BlurFrameLayout(context).apply {
                    tag = BLUR_VIEW_TAG
                }
                val radius = getCornerRadiusTop().toFloat()
                blur.blurController.apply {
                    cornerRadius = CornersRadius.custom(radius, radius, 0f, 0f)
                }
                val view = View(context)
                blur.addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                blur.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        v.refreshDrawableState()
                    }

                    override fun onViewDetachedFromWindow(v: View) = Unit
                })
                activeBlurViews.add(blur)
                appsView.addView(blur, 0)
            }
        }

        val launcherClass =
            findClassIfExists("com.miui.home.launcher.Launcher")
                ?: findClassIfExists("com.miui.home.launcher.BaseLauncher")
        launcherClass?.findMethodOrNull { name("onResume") }?.createAfterHook {
            synchronized(activeBlurViews) {
                for (blur in activeBlurViews) {
                    if (blur.isAttachedToWindow) {
                        blur.refreshDrawableState()
                    }
                }
            }
        }
    }
}
