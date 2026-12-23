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
package com.sevtinge.hyperceiler.libhook.rules.home.folder;

import static com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.Miui.isPad;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.api.DisplayUtils;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.BlurUtils;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class BigFolderIconBlur extends BaseHook {

    private volatile boolean isShowEditPanel;
    private final Map<FrameLayout, ImageView> mTrackedBlurs = Collections.synchronizedMap(new WeakHashMap<>());

    private void updateEditModeVisibility(boolean showEditPanel) {
        isShowEditPanel = showEditPanel;
        synchronized (mTrackedBlurs) {
            for (Map.Entry<FrameLayout, ImageView> entry : mTrackedBlurs.entrySet()) {
                FrameLayout dockBlur = entry.getKey();
                ImageView iconView = entry.getValue();
                if (dockBlur != null) {
                    dockBlur.setVisibility(showEditPanel ? View.GONE : View.VISIBLE);
                }
                if (iconView != null) {
                    iconView.setVisibility(showEditPanel ? View.VISIBLE : View.GONE);
                }
            }
        }
    }

    private void setAllDockBlurVisibility(int visibility) {
        synchronized (mTrackedBlurs) {
            for (FrameLayout dockBlur : mTrackedBlurs.keySet()) {
                if (dockBlur != null) {
                    dockBlur.setVisibility(visibility);
                }
            }
        }
    }

    @Override
    public void init() {
        Class<?> launcherCls = findClassIfExists("com.miui.home.launcher.Launcher");
        Class<?> folderIconCls = findClassIfExists("com.miui.home.launcher.FolderIcon");
        Class<?> launcherStateCls = findClassIfExists("com.miui.home.launcher.LauncherState");
        Class<?> dragViewCls = findClassIfExists("com.miui.home.launcher.DragView");
        Class<?> folderIcon2x2 = findClassIfExists("com.miui.home.launcher.folder.FolderIcon2x2");
        if (launcherCls == null || folderIconCls == null) {
            return;
        }

        Class<?> folderIcon2x2_4;
        Class<?> folderIcon2x2_9;
        if (isPad()) {
            folderIcon2x2_4 = findClassIfExists("com.miui.home.launcher.folder.FolderIcon4x4_16");
            folderIcon2x2_9 = findClassIfExists("com.miui.home.launcher.folder.FolderIcon3x3_9");
        } else {
            folderIcon2x2_4 = findClassIfExists("com.miui.home.launcher.folder.FolderIcon2x2_4");
            folderIcon2x2_9 = findClassIfExists("com.miui.home.launcher.folder.FolderIcon2x2_9");
        }

        hookAllConstructors(folderIconCls, new IMethodHook() {
            @Override
            public void after(HookParam param) {
                Context context = (Context) getObjectField(param.getThisObject(), "mContext");
                Object dockBlur = getAdditionalInstanceField(param.getThisObject(), "mDockBlur");
                if (dockBlur != null || context == null) {
                    return;
                }
                setAdditionalInstanceField(param.getThisObject(), "mDockBlur", new FrameLayout(context));
            }
        });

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
                    updateEditModeVisibility(!isShow);
                }
            });
        } else if (findMethodExactIfExists(launcherCls, "showEditPanel", boolean.class) != null) {
            findAndHookMethod(launcherCls, "showEditPanel", boolean.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    updateEditModeVisibility((boolean) param.getArgs()[0]);
                }
            });
        }

        hookAllMethods(launcherCls, "openFolder", new IMethodHook() {
            @Override
            public void after(HookParam param) {
                setAllDockBlurVisibility(View.GONE);
            }
        });

        if (findMethodExactIfExists(launcherCls, "closeFolder", boolean.class) != null) {
            findAndHookMethod(launcherCls, "closeFolder", boolean.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    if (!isShowEditPanel) {
                        setAllDockBlurVisibility(View.VISIBLE);
                    }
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
                    setAllDockBlurVisibility(isHomeState && !isShowEditPanel ? View.VISIBLE : View.GONE);
                }
            });
        }

        IMethodHook bigFolderIconBlur = new IMethodHook() {
            @Override
            public void after(HookParam param) {
                Object iconViewObj = getObjectField(param.getThisObject(), "mIconImageView");
                if (!(iconViewObj instanceof ImageView iconImageView)) {
                    return;
                }
                if (!(iconImageView.getParent() instanceof FrameLayout iconContainer)) {
                    return;
                }

                FrameLayout dockBlur = (FrameLayout) getAdditionalInstanceField(param.getThisObject(), "mDockBlur");
                if (dockBlur == null) {
                    dockBlur = new FrameLayout(iconImageView.getContext());
                    setAdditionalInstanceField(param.getThisObject(), "mDockBlur", dockBlur);
                }
                if (dockBlur.getParent() instanceof ViewGroup parent) {
                    parent.removeView(dockBlur);
                }
                dockBlur.removeAllViews();

                int folderWidth = DisplayUtils.dp2px(PrefsBridge.getInt("home_big_folder_icon_bg_width", 145));
                int folderHeight = DisplayUtils.dp2px(PrefsBridge.getInt("home_big_folder_icon_bg_height", 145));
                FrameLayout innerView = new FrameLayout(iconImageView.getContext());

                iconImageView.setVisibility(View.GONE);
                dockBlur.addView(innerView);

                new BlurUtils(dockBlur, "home_big_folder_icon_bg_custom");

                iconContainer.addView(dockBlur, 0);
                FrameLayout.LayoutParams lp1 = (FrameLayout.LayoutParams) dockBlur.getLayoutParams();
                lp1.gravity = Gravity.CENTER;
                if (isPad()) {
                    lp1.width = folderWidth * 2;
                    lp1.height = folderHeight * 2;
                } else {
                    lp1.width = folderWidth;
                    lp1.height = folderHeight;
                }
                dockBlur.setLayoutParams(lp1);
                mTrackedBlurs.put(dockBlur, iconImageView);
            }
        };

        Method folderIcon2x2_4OnFinishInflate =
            folderIcon2x2_4 != null ? findMethodExactIfExists(folderIcon2x2_4, "onFinishInflate") : null;
        Method folderIcon2x2_9OnFinishInflate =
            folderIcon2x2_9 != null ? findMethodExactIfExists(folderIcon2x2_9, "onFinishInflate") : null;

        if (folderIcon2x2_4OnFinishInflate != null && folderIcon2x2_9OnFinishInflate != null) {
            findAndHookMethod(folderIcon2x2_4, "onFinishInflate", bigFolderIconBlur);
            findAndHookMethod(folderIcon2x2_9, "onFinishInflate", bigFolderIconBlur);
        } else if (folderIcon2x2 != null && findMethodExactIfExists(folderIcon2x2, "onFinishInflate") != null) {
            findAndHookMethod(folderIcon2x2, "onFinishInflate", bigFolderIconBlur);
        }

        if (dragViewCls != null) {
            final String folderStateMethod =
                findMethodExactIfExists(launcherCls, "isFolderOpened") != null
                    ? "isFolderOpened"
                    : (findMethodExactIfExists(launcherCls, "isFolderShowing") != null ? "isFolderShowing" : null);

            hookAllConstructors(dragViewCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    View dragView = (View) param.getThisObject();
                    dragView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

                    Object dragInfo = getObjectField(param.getThisObject(), "mDragInfo");
                    Object launcher = getObjectField(param.getThisObject(), "mLauncher");
                    if (dragInfo == null || launcher == null || folderStateMethod == null) {
                        return;
                    }
                    int itemType = getIntField(dragInfo, "itemType");
                    boolean isFolderShowing = Boolean.TRUE.equals(callMethod(launcher, folderStateMethod));
                    if (!isFolderShowing && itemType == 21) {
                        new BlurUtils(dragView, "home_big_folder_icon_bg_custom");
                    }
                }
            });
        }
    }
}
