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

package com.sevtinge.hyperceiler.libhook.rules.securitycenter;

import android.os.AsyncTask;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class BypassAdbInstallVerify extends BaseHook {
    private static final String ACTIVITY_CLASS = "com.miui.permcenter.install.AdbInstallVerifyActivity";

    private Method mAdbInstallNetworkVerifyMethod;
    private Method mAdbInstallCallerMethod;

    @Override
    protected boolean useDexKit() {
        return true;
    }

    @Override
    protected boolean initDexKit() {
        mAdbInstallNetworkVerifyMethod = optionalMember("AdbInstallNetworkVerify", bridge ->
            bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(ClassMatcher.create().className(ACTIVITY_CLASS))
                    .usingStrings("connectivity")
                )).singleOrNull());

        mAdbInstallCallerMethod = optionalMember("AdbInstallCaller", bridge ->
            bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .usingStrings("AdbInstallActivity", "start request for adb install!")
                )).singleOrNull());

        return mAdbInstallNetworkVerifyMethod != null && mAdbInstallCallerMethod != null;
    }

    private static Field findAsyncTaskField(Class<?> activityClass, Class<?> taskClass) {
        Field fallback = null;
        for (Class<?> cur = activityClass; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (f.getType() == taskClass) {
                    f.setAccessible(true);
                    return f;
                }
                if (fallback == null && AsyncTask.class.isAssignableFrom(f.getType())) {
                    fallback = f;
                }
            }
        }
        if (fallback != null) {
            fallback.setAccessible(true);
        }
        return fallback;
    }

    @Override
    public void init() {
        if (mAdbInstallNetworkVerifyMethod == null || mAdbInstallCallerMethod == null) {
            return;
        }
        final Class<?> taskClass = mAdbInstallCallerMethod.getDeclaringClass();
        final Field taskField = findAsyncTaskField(mAdbInstallNetworkVerifyMethod.getDeclaringClass(), taskClass);

        hookMethod(mAdbInstallNetworkVerifyMethod, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                Object instance = param.getThisObject();
                Object taskInstance = newInstance(taskClass, instance);
                if (taskField != null) {
                    try {
                        taskField.set(instance, taskInstance);
                    } catch (Throwable t) {
                        XposedLog.w(TAG, getPackageName(), "Failed to assign AdbInstallVerify AsyncTask field", t);
                    }
                }
                callMethod(taskInstance, "executeOnExecutor", AsyncTask.THREAD_POOL_EXECUTOR, new Void[]{});
                param.setResult(null);
            }
        });
        hookMethod(mAdbInstallCallerMethod, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                param.setResult(null);
            }
        });
    }
}
