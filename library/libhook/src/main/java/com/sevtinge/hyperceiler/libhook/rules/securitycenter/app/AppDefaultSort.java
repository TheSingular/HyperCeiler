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
package com.sevtinge.hyperceiler.libhook.rules.securitycenter.app;

import android.os.Bundle;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.reflect.Field;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class AppDefaultSort extends BaseHook {

    private Class<?> mAppManagerCls;

    @Override
    public void init() {

        mAppManagerCls = findClassIfExists("com.miui.appmanager.AppManagerMainActivity");
        if (mAppManagerCls == null) return;

        findAndHookMethod(mAppManagerCls, "onCreate", Bundle.class, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                param.getArgs()[0] = checkBundle((Bundle) param.getArgs()[0]);
            }
        });

        Class<?> mFragXCls = findClassIfExists("androidx.fragment.app.Fragment");
        Class<?> fragType = null;
        for (Field field : mAppManagerCls.getDeclaredFields()) {
            Class<?> type = field.getType();
            if (android.app.Fragment.class.isAssignableFrom(type)
                || (mFragXCls != null && mFragXCls.isAssignableFrom(type))) {
                fragType = type;
                break;
            }
        }
        if (fragType != null) {
            hookAllMethods(fragType, "onActivityCreated", new IMethodHook() {
                @Override
                public void before(final HookParam param) {
                    try {
                        if (param.getArgs().length > 0) {
                            param.getArgs()[0] = checkBundle((Bundle) param.getArgs()[0]);
                        }
                    } catch (Throwable t) {
                        XposedLog.e(TAG, getPackageName(), "", t);
                    }
                }
            });
        }
    }

    public static Bundle checkBundle(Bundle bundle) {
        if (bundle == null) bundle = new Bundle();
        int order = PrefsBridge.getStringAsInt("security_center_app_default_sort", 0);
        bundle.putInt("current_sory_type", order - 1);
        bundle.putInt("current_sort_type", order - 1);
        return bundle;
    }
}
