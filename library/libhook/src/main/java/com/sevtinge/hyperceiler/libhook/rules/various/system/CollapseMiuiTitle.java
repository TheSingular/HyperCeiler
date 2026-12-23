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
package com.sevtinge.hyperceiler.libhook.rules.various.system;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class CollapseMiuiTitle extends BaseHook {

    @Override
    public void init() {
        Class<?> abvCls = findClassIfExists("com.miui.internal.widget.AbsActionBarView");

        int opt = PrefsBridge.getStringAsInt("various_collapse_miui_title", 0);

        if (abvCls != null)
            hookAllConstructors(abvCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    int expandState = resolveActionBarState("STATE_EXPAND", 1);
                    int collapseState = resolveActionBarState("STATE_COLLAPSE", 0);
                    BaseHook.setIntField(param.getThisObject(), "mExpandState",
                            (opt == 1 || opt == 3) ? collapseState : expandState);
                    BaseHook.setIntField(param.getThisObject(), "mInnerExpandState",
                            (opt == 1 || opt == 3) ? collapseState : expandState);
                    if (opt == 2 || opt == 3 || opt == 4)
                        BaseHook.setBooleanField(param.getThisObject(), "mResizable", false);
                }
            });

        abvCls = findClassIfExists("miuix.appcompat.internal.app.widget.ActionBarView");
        if (abvCls != null)
            hookAllConstructors(abvCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    try {
                        setExpandState(param.getThisObject(), opt == 1 || opt == 3);
                        setResizable(param.getThisObject(), opt == 3 || opt == 4);
                    } catch (Throwable ignore) {
                    }
                }
            });
    }

    private int resolveActionBarState(String fieldName, int fallback) {
        Class<?> actionBarCls = findClassIfExists("miuix.appcompat.app.ActionBar");
        if (actionBarCls == null) {
            actionBarCls = findClassIfExists("miui.app.ActionBar");
        }
        if (actionBarCls != null) {
            try {
                Object val = BaseHook.getStaticObjectField(actionBarCls, fieldName);
                if (val instanceof Integer i) return i;
            } catch (Throwable ignore) {
            }
        }
        return fallback;
    }

    private void setExpandState(Object obj, boolean collapse) {
        int targetState = collapse
                ? resolveActionBarState("STATE_COLLAPSE", 0)
                : resolveActionBarState("STATE_EXPAND", 1);
        BaseHook.callMethod(obj, "setExpandState", targetState);
    }

    private void setResizable(Object obj, boolean state) {
        if (state) {
            com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(obj, "setResizable", false);
        } else {
            com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(obj, "setResizable", true);
        }
    }
}
