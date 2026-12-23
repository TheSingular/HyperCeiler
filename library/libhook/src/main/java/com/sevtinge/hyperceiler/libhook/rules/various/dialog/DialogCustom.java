/*
 * This file is part of HyperCeiler.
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
package com.sevtinge.hyperceiler.libhook.rules.various.dialog;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.api.DisplayUtils;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.blur.BlurUtils;

import java.lang.reflect.Method;
import java.util.LinkedList;
import java.util.List;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class DialogCustom extends BaseHook {

    Context mContext;
    View mParentPanel = null;

    Class<?> mAlertControllerCls;
    Class<?> mDialogParentPanelCls;

    int mDialogGravity;
    int mDialogHorizontalMargin;
    int mDialogBottomMargin;

    @Override
    public void init() {

        if (getPackageName().equals("com.miui.home")) {
            mAlertControllerCls = findClassIfExists("miui.home.lib.dialog.AlertController");
        } else {
            mAlertControllerCls = findClassIfExists("miuix.appcompat.app.AlertController");
        }
        mDialogParentPanelCls = findClassIfExists("miuix.internal.widget.DialogParentPanel");

        List<Method> mAllMethodList = new LinkedList<>();

        if (mAlertControllerCls == null) return;

        if (PrefsBridge.getBoolean("various_dialog_window_blur")) {
            hookAllConstructors(mAlertControllerCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    Window mWindow = (Window) getObjectField(param.getThisObject(), "mWindow");
                    if (mWindow == null) return;
                    mWindow.getAttributes().setBlurBehindRadius(PrefsBridge.getInt("various_dialog_window_blur_radius", 60)); // android.R.styleable.Window_windowBlurBehindRadius
                    mWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                }
            });
        }

        boolean hasSetupDialogPanel = false;
        boolean hasUpdateDialogPanel = false;
        boolean hasUpdateDialogPanelByWindowInsets = false;
        boolean hasUpdateDialogPanelLayoutParams = false;
        boolean hasUpdateParentPanelMarginByWindowInsets = false;

        for (Method method : mAlertControllerCls.getDeclaredMethods()) {
            switch (method.getName()) {
                case "setupDialogPanel" -> hasSetupDialogPanel = true;
                case "updateDialogPanel" -> hasUpdateDialogPanel = true;
                case "updateDialogPanelByWindowInsets" -> hasUpdateDialogPanelByWindowInsets = true;
                case "updateDialogPanelLayoutParams" -> hasUpdateDialogPanelLayoutParams = true;
                case "updateParentPanelMarginByWindowInsets" -> hasUpdateParentPanelMarginByWindowInsets = true;
            }
            mAllMethodList.add(method);
        }

        mDialogGravity = PrefsBridge.getStringAsInt("various_dialog_gravity", 0);
        mDialogHorizontalMargin = PrefsBridge.getInt("various_dialog_margin_horizontal", 0);
        mDialogBottomMargin = PrefsBridge.getInt("various_dialog_margin_bottom", 0);

        IMethodHook panelHook = new IMethodHook() {
            @Override
            public void after(HookParam param) {
                View parentPanel = (View) getObjectField(param.getThisObject(), "mParentPanel");
                if (parentPanel == null) return;
                mParentPanel = parentPanel;
                mContext = parentPanel.getContext();
                if (parentPanel.getLayoutParams() instanceof FrameLayout.LayoutParams layoutParams) {
                    if (mDialogGravity != 0) {
                        layoutParams.width = FrameLayout.LayoutParams.MATCH_PARENT;
                        layoutParams.gravity = mDialogGravity == 1 ? Gravity.CENTER : Gravity.BOTTOM | Gravity.CENTER;
                        layoutParams.setMarginStart(mDialogHorizontalMargin == 0 ? 0 : DisplayUtils.dp2px(mDialogHorizontalMargin));
                        layoutParams.setMarginEnd(mDialogHorizontalMargin == 0 ? 0 : DisplayUtils.dp2px(mDialogHorizontalMargin));
                        layoutParams.bottomMargin = mDialogGravity == 1 ? 0 : DisplayUtils.dp2px(mDialogBottomMargin);
                    }
                    parentPanel.setLayoutParams(layoutParams);
                }
                new BlurUtils(parentPanel, "various_dialog_bg_blur");
            }
        };

        if (hasSetupDialogPanel) {
            findAndHookMethod(mAlertControllerCls, "setupDialogPanel", Configuration.class, panelHook);
        } else if (hasUpdateDialogPanel) {
            hookAllMethods(mAlertControllerCls, "updateDialogPanel", panelHook);
        }
        if (hasUpdateDialogPanelByWindowInsets) {
            hookAllMethods(mAlertControllerCls, "updateDialogPanelByWindowInsets", panelHook);
        }
        if (hasUpdateDialogPanelLayoutParams) {
            hookAllMethods(mAlertControllerCls, "updateDialogPanelLayoutParams", panelHook);
        }
        if (hasUpdateParentPanelMarginByWindowInsets) {
            try {
                hookAllMethods(mAlertControllerCls, "updateParentPanelMarginByWindowInsets", panelHook);
            } catch (Exception e) {
                XposedLog.e(TAG, getPackageName(), e);
            }
        }
    }

}
