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

package com.sevtinge.hyperceiler.libhook.rules.thememanager;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class AllowDownloadMore extends BaseHook {
    private Class<?> mDownloadCounterClass;
    private Method mDownloadListSizeMethod;

    @Override
    protected boolean useDexKit() {
        return true;
    }

    @Override
    protected boolean initDexKit() {
        mDownloadCounterClass = optionalMember("DownloadCounter", bridge ->
            bridge.findClass(FindClass.create()
                .matcher(ClassMatcher.create()
                    .usingStrings("anonymous_use_resources")
                )).singleOrNull());

        if (mDownloadCounterClass == null) {
            return true;
        }

        mDownloadListSizeMethod = optionalMember("DownloadListSize", bridge -> {
            MethodData methodData1 = bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(mDownloadCounterClass)
                    .returnType(int.class)
                    .usingNumbers(0)
                )).singleOrNull();
            MethodDataList methodData2 = bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(mDownloadCounterClass)
                    .returnType(int.class)
                ));
            if (methodData1 != null) {
                methodData2.remove(methodData1);
            }
            if (methodData2.size() == 1) {
                return methodData2.get(0);
            }
            return null;
        });
        return true;
    }

    @Override
    public void init() {
        if (mDownloadListSizeMethod == null) {
            XposedLog.w(TAG, getPackageName(), "AllowDownloadMore: anonymous download limit absent in this ROM; skip");
            return;
        }
        hookMethod(mDownloadListSizeMethod, new IMethodHook() {
            @Override
            public void after(HookParam param) {
                param.setResult(1);
            }
        });
    }
}
