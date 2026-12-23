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

import android.view.View;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.reflect.Field;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class MiuiAppNoOverScroll extends BaseHook {


    @Override
    public void init() {

        Class<?> mSpringBackCls = findClassIfExists("miuix.springback.view.SpringBackLayout");
        Class<?> mRemixRvCls = findClassIfExists("androidx.recyclerview.widget.RemixRecyclerView");

        try {
            if (mSpringBackCls != null) {
                final Field springBackField = findAccessibleField(mSpringBackCls, "mSpringBackEnable");
                if (springBackField != null) {
                    hookAllConstructors(mSpringBackCls, new IMethodHook() {
                        @Override
                        public void after(HookParam param) {
                            disableSpringBack(param.getThisObject(), springBackField);
                        }
                    });
                }

                if (findMethodExactIfExists(mSpringBackCls, "setSpringBackEnable", boolean.class) != null) {
                    findAndHookMethod(mSpringBackCls, "setSpringBackEnable", boolean.class, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            if (springBackField != null) {
                                disableSpringBack(param.getThisObject(), springBackField);
                            }
                            param.getArgs()[0] = false;
                        }
                    });
                }
            }

            if (mRemixRvCls != null) {
                final Field remixSpringBackField = findAccessibleField(mRemixRvCls, "mSpringBackEnable");
                hookAllConstructors(mRemixRvCls, new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        ((View) param.getThisObject()).setOverScrollMode(View.OVER_SCROLL_NEVER);
                        if (remixSpringBackField != null) {
                            disableSpringBack(param.getThisObject(), remixSpringBackField);
                        }
                    }
                });
                if (findMethodExactIfExists(mRemixRvCls, "setSpringEnabled", boolean.class) != null) {
                    findAndHookMethod(mRemixRvCls, "setSpringEnabled", boolean.class, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            if (remixSpringBackField != null) {
                                disableSpringBack(param.getThisObject(), remixSpringBackField);
                            }
                            param.getArgs()[0] = false;
                        }
                    });
                }
            }
        } catch (Throwable e) {
            XposedLog.e(TAG, getPackageName(), "MiuiAppNoOverScroll init failed", e);
        }
    }

    private static Field findAccessibleField(Class<?> clazz, String name) {
        Field field = findFieldIfExists(clazz, name);
        if (field != null) {
            field.setAccessible(true);
        }
        return field;
    }

    private static void disableSpringBack(Object target, Field cachedField) {
        if (cachedField != null) {
            try {
                cachedField.setBoolean(target, false);
                return;
            } catch (IllegalAccessException ignored) {
            }
        }
        setBooleanField(target, "mSpringBackEnable", false);
    }
}
