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
package com.sevtinge.hyperceiler.libhook.rules.home.dock;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.api.DisplayUtils;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.BlurUtils;

import java.lang.ref.WeakReference;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class DockCustom extends BaseHook {
    private static final String DOCK_VIEW_TAG = "hyperceiler_dock_custom";

    private volatile WeakReference<FrameLayout> mDockViewRef = new WeakReference<>(null);
    private volatile boolean isFolderShowing;
    private volatile boolean isShowEditPanel;

    private void setDockVisibility(int visibility) {
        FrameLayout dockView = mDockViewRef.get();
        if (dockView != null) {
            dockView.setVisibility(visibility);
        }
    }

    @Override
    public void init() {
        Class<?> launcherCls = findClassIfExists("com.miui.home.launcher.Launcher");
        Class<?> launcherStateCls = findClassIfExists("com.miui.home.launcher.LauncherState");
        Class<?> blurUtilsCls = findClassIfExists("com.miui.home.launcher.common.BlurUtils");
        if (launcherCls == null) {
            return;
        }

        findAndHookMethod(launcherCls, "onCreate", Bundle.class, new IMethodHook() {
            @Override
            public void after(HookParam param) {
                Object searchBarObj = callMethod(param.getThisObject(), "getSearchBarContainer");
                if (!(searchBarObj instanceof FrameLayout searchBarContainer)) {
                    return;
                }
                if (!(searchBarContainer.getParent() instanceof ViewGroup searchEdgeLayout)) {
                    return;
                }
                View existing = searchEdgeLayout.findViewWithTag(DOCK_VIEW_TAG);
                if (existing != null) {
                    searchEdgeLayout.removeView(existing);
                }

                int dockHeight = DisplayUtils.dp2px(PrefsBridge.getInt("home_dock_bg_height", 80));
                int dockMargin = DisplayUtils.dp2px(PrefsBridge.getInt("home_dock_bg_margin_horizontal", 30));
                int dockBottomMargin = DisplayUtils.dp2px(PrefsBridge.getInt("home_dock_bg_margin_bottom", 30));

                FrameLayout dockView = new FrameLayout(searchBarContainer.getContext());
                dockView.setTag(DOCK_VIEW_TAG);
                FrameLayout.LayoutParams layoutParams =
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dockHeight);
                layoutParams.gravity = Gravity.BOTTOM;
                layoutParams.setMargins(dockMargin, 0, dockMargin, dockBottomMargin);
                dockView.setLayoutParams(layoutParams);
                searchEdgeLayout.addView(dockView, 0);

                new BlurUtils(dockView, "home_dock_bg_custom");
                mDockViewRef = new WeakReference<>(dockView);
            }
        });

        String folderStateMethod =
            findMethodExactIfExists(launcherCls, "isFolderOpened") != null
                ? "isFolderOpened"
                : (findMethodExactIfExists(launcherCls, "isFolderShowing") != null ? "isFolderShowing" : null);
        if (folderStateMethod != null) {
            findAndHookMethod(launcherCls, folderStateMethod, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    if (param.getResult() instanceof Boolean opened) {
                        isFolderShowing = opened;
                    }
                }
            });
        }

        Class<?> editModeStateCls = findClassIfExists("com.miui.home.launcher.compat.EditModeViewVisibilityAnimConfig$State");
        if (editModeStateCls != null && findMethodExactIfExists(launcherCls, "changeEditPanel", editModeStateCls) != null) {
            findAndHookMethod(launcherCls, "changeEditPanel", editModeStateCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    Object state = param.getArgs()[0];
                    if (state == null) {
                        return;
                    }
                    boolean isShow = Boolean.TRUE.equals(callMethod(state, "isShow"));
                    isShowEditPanel = !isShow;
                    setDockVisibility(isShowEditPanel ? View.GONE : View.VISIBLE);
                }
            });
        } else if (findMethodExactIfExists(launcherCls, "showEditPanel", boolean.class) != null) {
            findAndHookMethod(launcherCls, "showEditPanel", boolean.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    isShowEditPanel = (boolean) param.getArgs()[0];
                    setDockVisibility(isShowEditPanel ? View.GONE : View.VISIBLE);
                }
            });
        }

        hookAllMethods(launcherCls, "openFolder", new IMethodHook() {
            @Override
            public void after(HookParam param) {
                isFolderShowing = true;
                setDockVisibility(View.GONE);
            }
        });

        if (findMethodExactIfExists(launcherCls, "closeFolder", boolean.class) != null) {
            findAndHookMethod(launcherCls, "closeFolder", boolean.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    isFolderShowing = false;
                    if (!isShowEditPanel) {
                        setDockVisibility(View.VISIBLE);
                    }
                }
            });
        }

        if (blurUtilsCls != null
            && launcherStateCls != null
            && findMethodExactIfExists(blurUtilsCls, "fastBlurWhenEnterRecents", launcherCls, launcherStateCls, boolean.class) != null) {
            findAndHookMethod(blurUtilsCls, "fastBlurWhenEnterRecents", launcherCls, launcherStateCls, boolean.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    setDockVisibility(View.GONE);
                }
            });
        }

        if (launcherStateCls != null && findMethodExactIfExists(launcherCls, "onStateSetStart", launcherStateCls) != null) {
            findAndHookMethod(launcherCls, "onStateSetStart", launcherStateCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    Object state = param.getArgs()[0];
                    if (state == null) {
                        return;
                    }
                    String stateName = state.getClass().getSimpleName();
                    boolean isHomeState = "LauncherState".equals(stateName) || "NormalState".equals(stateName);
                    if (isHomeState && !isFolderShowing && !isShowEditPanel) {
                        setDockVisibility(View.VISIBLE);
                    } else {
                        setDockVisibility(View.GONE);
                    }
                }
            });
        }
    }
}
