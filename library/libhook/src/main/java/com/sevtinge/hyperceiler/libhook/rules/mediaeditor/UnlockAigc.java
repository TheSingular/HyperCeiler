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

package com.sevtinge.hyperceiler.libhook.rules.mediaeditor;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.reflect.Constructor;
import java.util.Collections;
import java.util.List;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class UnlockAigc extends BaseHook {

    @Override
    public void init() {
        Class<?> cls = findClassIfExists("com.miui.mediaeditor.aigc.AISupportItem");
        if (cls == null) return;

        boolean hooked = false;
        for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
            if (ctor.isSynthetic()) continue;
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length >= 2
                && params[0] == String.class
                && List.class.isAssignableFrom(params[1])) {
                final boolean hasUnsupportList = params.length >= 3 && List.class.isAssignableFrom(params[2]);
                Object[] hookArgs = new Object[params.length + 1];
                System.arraycopy(params, 0, hookArgs, 0, params.length);
                hookArgs[params.length] = new IMethodHook() {
                    @Override
                    public void before(HookParam param) {
                        param.getArgs()[1] = Collections.singletonList("*");
                        if (hasUnsupportList) {
                            param.getArgs()[2] = Collections.emptyList();
                        }
                    }
                };
                findAndHookConstructor(cls, hookArgs);
                hooked = true;
            }
        }
        if (!hooked) {
            XposedLog.w(TAG, getPackageName(), "No matching AISupportItem constructor found");
        }
    }
}
