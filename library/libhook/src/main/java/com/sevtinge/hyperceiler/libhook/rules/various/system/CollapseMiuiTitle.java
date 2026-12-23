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
        final int expandState = resolveActionBarState("STATE_EXPAND", 1);
        final int collapseState = resolveActionBarState("STATE_COLLAPSE", 0);
        final int targetExpandState = (opt == 1 || opt == 3) ? collapseState : expandState;

        if (abvCls != null) {
            hookAllConstructors(abvCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    BaseHook.setIntField(param.getThisObject(), "mExpandState", targetExpandState);
                    BaseHook.setIntField(param.getThisObject(), "mInnerExpandState", targetExpandState);
                    if (opt == 2 || opt == 3 || opt == 4) {
                        BaseHook.setBooleanField(param.getThisObject(), "mResizable", false);
                    }
                }
            });
        }

        abvCls = findClassIfExists("miuix.appcompat.internal.app.widget.ActionBarView");
        if (abvCls != null) {
            final boolean resizable = !(opt == 3 || opt == 4);
            hookAllConstructors(abvCls, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    try {
                        BaseHook.callMethod(param.getThisObject(), "setExpandState", targetExpandState);
                        BaseHook.callMethod(param.getThisObject(), "setResizable", resizable);
                    } catch (Throwable ignore) {
                    }
                }
            });
        }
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
}
