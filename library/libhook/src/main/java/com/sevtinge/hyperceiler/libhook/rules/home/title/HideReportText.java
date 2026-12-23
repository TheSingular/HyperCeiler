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

package com.sevtinge.hyperceiler.libhook.rules.home.title;

import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class HideReportText extends BaseHook {
    private final ThreadLocal<Boolean> mInUninstallDialogInit = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Override
    public void init() {
        Class<?> dialogClass = findClassIfExists("com.miui.home.launcher.uninstall.BaseUninstallDialog");
        Class<?> shortcutInfoClass = findClassIfExists("com.miui.home.launcher.ShortcutInfo");
        if (dialogClass == null || shortcutInfoClass == null) {
            return;
        }

        hookAllMethods(shortcutInfoClass, "getInstallerPackageName", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                if (Boolean.TRUE.equals(mInUninstallDialogInit.get())) {
                    param.setResult("com.xiaomi.market");
                }
            }
        });

        hookAllMethods(dialogClass, "init", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                mInUninstallDialogInit.set(Boolean.TRUE);
            }

            @Override
            public void after(HookParam param) {
                mInUninstallDialogInit.remove();
            }
        });
    }
}
