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
package com.sevtinge.hyperceiler.libhook.rules.home.drawer;

import static com.sevtinge.hyperceiler.libhook.utils.api.DisplayUtils.dp2px;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ViewSwitcher;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.MiBlurUtils;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.MiBlurUtilsKt;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class AllAppsContainerViewSuperBlur extends BaseHook {
    private static final String BLUR_VIEW_TAG = "hyperceiler_all_apps_super_blur";

    @Override
    public void init() {
        Class<?> baseAllAppsClass = findClassIfExists("com.miui.home.launcher.allapps.BaseAllAppsContainerView");
        if (baseAllAppsClass == null) {
            return;
        }
        findAndHookMethod(baseAllAppsClass, "onFinishInflate",
            new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    Object categoryObj = getObjectField(param.getThisObject(), "mCategoryContainer");
                    if (!(categoryObj instanceof ViewSwitcher mCategoryContainer)) {
                        return;
                    }
                    if (!(mCategoryContainer.getParent() instanceof ViewGroup appsView)) {
                        return;
                    }
                    View existing = appsView.findViewWithTag(BLUR_VIEW_TAG);
                    if (existing != null) {
                        appsView.removeView(existing);
                    }

                    Context context = mCategoryContainer.getContext();
                    FrameLayout frameLayout = new FrameLayout(context);
                    frameLayout.setTag(BLUR_VIEW_TAG);
                    View blurView = new View(context);
                    frameLayout.addView(
                        blurView,
                        new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    );
                    MiBlurUtils.setPassWindowBlurEnabled(blurView, true);
                    MiBlurUtils.setMiBackgroundBlurMode(blurView, 1);
                    MiBlurUtils.setMiBackgroundBlurRadius(
                        blurView,
                        PrefsBridge.getInt("drawer_background_blur_degree", 200)
                    );
                    MiBlurUtils.clearMiBackgroundBlendColor(blurView);
                    int alpha = AppsTool.isDarkMode(context) ? 100 : 140;
                    MiBlurUtils.addMiBackgroundBlendColor(blurView, Color.argb(alpha, 0, 0, 0), 103);
                    MiBlurUtils.setMiViewBlurMode(blurView, 1);
                    MiBlurUtilsKt.INSTANCE.setBlurRoundRect(
                        blurView,
                        dp2px(PrefsBridge.getInt("home_drawer_blur_super_radius", 30))
                    );
                    blurView.setBackgroundColor(PrefsBridge.getInt("home_drawer_blur_super_bg_color", 0));
                    appsView.addView(frameLayout, 0);
                }
            }
        );
    }
}
