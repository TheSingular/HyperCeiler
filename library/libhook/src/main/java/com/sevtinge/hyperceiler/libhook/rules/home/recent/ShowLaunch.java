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
package com.sevtinge.hyperceiler.libhook.rules.home.recent;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class ShowLaunch extends BaseHook {
    // from XiaomiHelper by HowieHChen
    @Override
    public void init() {
        Class<?> navStubViewClass = findClassIfExists("com.miui.home.recents.NavStubView");
        if (navStubViewClass != null
            && findMethodExactIfExists(navStubViewClass, "changeAlphaScaleForFsGesture", float.class, float.class) != null) {
            findAndHookMethod(navStubViewClass, "changeAlphaScaleForFsGesture", float.class, float.class, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    float alphaRatio = PrefsBridge.getInt("home_recent_show_launch_alpha", 100) / 100f;
                    float currentAlpha = (float) param.getArgs()[0];
                    param.getArgs()[0] = (1.0f - alphaRatio) * currentAlpha + alphaRatio;
                }
            });
        }

        Class<?> overviewStateClass = findClassIfExists("com.miui.home.recents.OverviewState");
        if (overviewStateClass != null) {
            if (findMethodExactIfExists(overviewStateClass, "getShortcutMenuLayerAlpha") != null) {
                findAndHookMethod(overviewStateClass, "getShortcutMenuLayerAlpha", new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        if (!(param.getResult() instanceof Float originalAlpha)) {
                            return;
                        }
                        float alphaRatio = PrefsBridge.getInt("home_recent_show_launch_alpha", 100) / 100f;
                        param.setResult((1.0f - alphaRatio) * originalAlpha + alphaRatio);
                    }
                });
            }
            if (findMethodExactIfExists(overviewStateClass, "getShortcutMenuLayerScale") != null) {
                findAndHookMethod(overviewStateClass, "getShortcutMenuLayerScale", new IMethodHook() {
                    @Override
                    public void before(HookParam param) {
                        param.setResult(PrefsBridge.getInt("home_recent_show_launch_size", 95) / 100f);
                    }
                });
            }
        }
    }
}
