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
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;

public class MiuiAppNoOverScroll extends BaseHook {


    @Override
    public void init() {

        Class<?> mSpringBackCls = findClassIfExists("miuix.springback.view.SpringBackLayout");
        Class<?> mRemixRvCls = findClassIfExists("androidx.recyclerview.widget.RemixRecyclerView");

        try {
            if (mSpringBackCls != null) {
                boolean hasSpringBackField = findFieldIfExists(mSpringBackCls, "mSpringBackEnable") != null;
                if (hasSpringBackField) {
                    hookAllConstructors(mSpringBackCls, new IMethodHook() {
                        @Override
                        public void after(HookParam param) {
                            setBooleanField(param.getThisObject(), "mSpringBackEnable", false);
                        }
                    });
                }

                if (findMethodExactIfExists(mSpringBackCls, "setSpringBackEnable", boolean.class) != null) {
                    findAndHookMethod(mSpringBackCls, "setSpringBackEnable", boolean.class, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            if (hasSpringBackField) {
                                setBooleanField(param.getThisObject(), "mSpringBackEnable", false);
                            }
                            param.getArgs()[0] = false;
                        }
                    });
                }
            }

            if (mRemixRvCls != null) {
                boolean hasRemixSpringBackField = findFieldIfExists(mRemixRvCls, "mSpringBackEnable") != null;
                hookAllConstructors(mRemixRvCls, new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        ((View) param.getThisObject()).setOverScrollMode(View.OVER_SCROLL_NEVER);
                        if (hasRemixSpringBackField) {
                            setBooleanField(param.getThisObject(), "mSpringBackEnable", false);
                        }
                    }
                });
                if (findMethodExactIfExists(mRemixRvCls, "setSpringEnabled", boolean.class) != null) {
                    findAndHookMethod(mRemixRvCls, "setSpringEnabled", boolean.class, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            if (hasRemixSpringBackField) {
                                setBooleanField(param.getThisObject(), "mSpringBackEnable", false);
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
}
