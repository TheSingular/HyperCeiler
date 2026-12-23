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

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindField;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class DisableRootedCheck extends BaseHook {
    private static final String[] EXCLUDED_CHECK_ROOT_PREFIXES = {
        "com.xiaomi.onetrack.",
        "com.yandex.",
        "com.my.target.",
        "io.appmetrica.",
        "miuix."
    };

    private Method mReturnEnvironmentMethod;
    private Class<?> mClientApiRequestClass;
    private Method mEnvironmentPutMethod;
    private Class<?> mRiskAppClass;
    private Field mRiskAppField;
    private Method mUnsetEnvironmentMethod;
    private List<Method> mSetEnvironmentMethods = Collections.emptyList();
    private List<Method> mCheckRootMethods = Collections.emptyList();

    @Override
    protected boolean useDexKit() {
        return true;
    }

    @Override
    protected boolean initDexKit() {
        mReturnEnvironmentMethod = optionalMember("ReturnEnvironment", bridge ->
            bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .usingStrings("Invalid Task , reason:  [canceled, ")
                )).singleOrNull());

        if (mReturnEnvironmentMethod != null) {
            mClientApiRequestClass = optionalMember("ClientApiRequest", bridge ->
                bridge.findClass(FindClass.create()
                    .matcher(ClassMatcher.create()
                        .usingStrings("ClientApiRequest")
                    )).singleOrNull());

            mRiskAppClass = optionalMember("RiskAppClass", bridge ->
                bridge.findClass(FindClass.create()
                    .matcher(ClassMatcher.create()
                        .usingStrings("RiskAppManager")
                    )).singleOrNull());

            if (mClientApiRequestClass != null && mRiskAppClass != null) {
                mEnvironmentPutMethod = optionalMember("EnvironmentPut", bridge ->
                    bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .declaredClass(mClientApiRequestClass)
                            .returnType(boolean.class)
                        )).singleOrNull());

                mRiskAppField = optionalMember("RiskApp", bridge ->
                    bridge.findField(FindField.create()
                        .matcher(FieldMatcher.create()
                            .type(mRiskAppClass)
                            .modifiers(Modifier.PRIVATE)
                        )).singleOrNull());

                mUnsetEnvironmentMethod = optionalMember("UnsetEnvironment", bridge ->
                    bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .usingStrings("RiskAppManager")
                        )).singleOrNull());

                mSetEnvironmentMethods = optionalMemberList("SetEnvironment", bridge ->
                    bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .returnType(void.class)
                            .paramTypes(mClientApiRequestClass)
                            .declaredClass(mRiskAppClass)
                        )));
            }
        }

        mCheckRootMethods = optionalMemberList("CheckRoot", bridge -> {
            MethodDataList methods = bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .usingStrings("/system/bin/")
                    .returnType(boolean.class)
                ));
            methods.removeIf(methodData -> isExcludedSdkClass(methodData.getClassName()));
            return methods;
        });

        return true;
    }

    private static boolean isExcludedSdkClass(String className) {
        if (className == null) return false;
        for (String prefix : EXCLUDED_CHECK_ROOT_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void init() {
        boolean hasEnvironmentHook = mReturnEnvironmentMethod != null
            && mClientApiRequestClass != null
            && mEnvironmentPutMethod != null
            && mRiskAppField != null;

        if (!hasEnvironmentHook && mCheckRootMethods.isEmpty()) {
            XposedLog.w(TAG, getPackageName(), "DisableRootedCheck anchors not found in this ROM; skip");
            return;
        }

        if (hasEnvironmentHook) {
            hookMethod(mReturnEnvironmentMethod, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    Object obj = param.getArgs()[0];
                    if (mClientApiRequestClass.isInstance(obj)) {
                        callMethod(obj, mEnvironmentPutMethod.getName());
                        Object thisObj = param.getThisObject();
                        Object cField = getObjectField(thisObj, mRiskAppField.getName());
                        if (cField != null) {
                            for (Method method : mSetEnvironmentMethods) {
                                if (!method.equals(mUnsetEnvironmentMethod)) {
                                    callMethod(cField, method.getName(), obj);
                                }
                            }
                        }
                    }
                }
            });
        }

        for (Method method : mCheckRootMethods) {
            if (isExcludedSdkClass(method.getDeclaringClass().getName())) continue;
            XposedLog.d(TAG, getPackageName(), "Current hooking method is " + method);
            hookMethod(method, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    param.setResult(false);
                }
            });
        }
    }
}
