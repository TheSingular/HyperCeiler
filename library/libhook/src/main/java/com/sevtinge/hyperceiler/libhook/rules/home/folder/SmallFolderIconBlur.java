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

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class SmallFolderIconBlur extends BaseHook {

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

    private ImageView resolveIconImageView(Object folderIcon) {
        if (findFieldIfExists(folderIcon.getClass(), "mImageView") != null) {
            Object v = getObjectField(folderIcon, "mImageView");
            if (v instanceof ImageView iv) {
                return iv;
            }
        }
        if (findFieldIfExists(folderIcon.getClass(), "mIconImageView") != null) {
            Object v = getObjectField(folderIcon, "mIconImageView");
            if (v instanceof ImageView iv) {
                return iv;
            }
        }
        return null;
    }

    @Override
    public void init() {
        Class<?> launcherCls = findClassIfExists("com.miui.home.launcher.Launcher");
        Class<?> folderIconCls = findClassIfExists("com.miui.home.launcher.FolderIcon");
        Class<?> folderIcon1x1Cls = findClassIfExists("com.miui.home.launcher.folder.FolderIcon1x1");
        Class<?> launcherStateCls = findClassIfExists("com.miui.home.launcher.LauncherState");
        if (launcherCls == null || folderIconCls == null) {
            return;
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

        IMethodHook dockBlurHook = new IMethodHook() {
            @Override
            public void after(HookParam param) {
                ImageView iconImageView = resolveIconImageView(param.getThisObject());
                if (iconImageView == null) {
                    return;
                }
                if (!(iconImageView.getParent() instanceof FrameLayout iconContainer)) {
                    return;
                }

                Context context = iconImageView.getContext();
                int folderIconSize = DisplayUtils.dp2px(PrefsBridge.getInt("home_small_folder_icon_bg_size", 56));
                FrameLayout dockBlur = (FrameLayout) getAdditionalInstanceField(param.getThisObject(), "mDockBlur");
                if (dockBlur == null) {
                    dockBlur = new FrameLayout(context);
                    setAdditionalInstanceField(param.getThisObject(), "mDockBlur", dockBlur);
                }
                if (dockBlur.getParent() instanceof ViewGroup parent) {
                    parent.removeView(dockBlur);
                }
                dockBlur.removeAllViews();

                FrameLayout innerView = new FrameLayout(context);
                iconImageView.setVisibility(View.GONE);
                dockBlur.addView(innerView);
                new BlurUtils(dockBlur, "home_small_folder_icon_bg_custom");
                iconContainer.addView(dockBlur, 0);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dockBlur.getLayoutParams();
                lp.gravity = Gravity.CENTER;
                lp.height = folderIconSize;
                lp.width = folderIconSize;
                dockBlur.setLayoutParams(lp);
                mTrackedBlurs.put(dockBlur, iconImageView);
            }
        };

        if (folderIcon1x1Cls != null && findMethodExactIfExists(folderIcon1x1Cls, "onFinishInflate") != null) {
            findAndHookMethod(folderIcon1x1Cls, "onFinishInflate", dockBlurHook);
        } else if (findMethodExactIfExists(folderIconCls, "onFinishInflate") != null) {
            findAndHookMethod(folderIconCls, "onFinishInflate", dockBlurHook);
        }
    }
}
