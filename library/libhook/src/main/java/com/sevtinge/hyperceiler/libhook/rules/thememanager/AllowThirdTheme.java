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
package com.sevtinge.hyperceiler.libhook.rules.thememanager;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.api.ContextUtils;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.guard.RearScreenFlowGuard;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;

import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;
import miui.drm.DrmManager;

public class AllowThirdTheme extends BaseHook {
    private Method mCheckRightsIsLegalMethod;

    @Override
    protected boolean useDexKit() {
        return true;
    }

    @Override
    protected boolean initDexKit() {
        mCheckRightsIsLegalMethod = optionalMember("CheckRightsIsLegal", bridge ->
            bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .usingStrings("theme", "ThemeManagerTag", "/system", "check rights isLegal: ")
                )).singleOrNull());

        if (mCheckRightsIsLegalMethod == null) {
            mCheckRightsIsLegalMethod = optionalMember("CheckRightsIsLegalGlobal", bridge ->
                bridge.findMethod(FindMethod.create()
                    .matcher(MethodMatcher.create()
                        .usingStrings("DrmService", "check rights file: ")
                        .returnType("miui.drm.DrmManager$DrmResult")
                    )).singleOrNull());
        }
        return true;
    }

    @Override
    public void init() {
        runOnApplicationAttach(RearScreenFlowGuard::ensureActivityTrackerRegistered);

        boolean hooked = false;
        if (mCheckRightsIsLegalMethod != null) {
            hookMethod(mCheckRightsIsLegalMethod, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (RearScreenFlowGuard.isRearScreenActivityActive(
                        ContextUtils.getContextNoError(ContextUtils.FLAG_CURRENT_APP)
                    )) {
                        return;
                    }
                    param.setResult(DrmManager.DrmResult.DRM_SUCCESS);
                }
            });
            hooked = true;
        }

        // Direct DrmManager.isLegal hook covers ValidateAfterApplyTask and RemoteIconMgr as well.
        try {
            for (Method method : DrmManager.class.getDeclaredMethods()) {
                if ("isLegal".equals(method.getName()) && method.getReturnType() == DrmManager.DrmResult.class) {
                    hookMethod(method, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            if (RearScreenFlowGuard.isRearScreenActivityActive(
                                ContextUtils.getContextNoError(ContextUtils.FLAG_CURRENT_APP)
                            )) {
                                return;
                            }
                            param.setResult(DrmManager.DrmResult.DRM_SUCCESS);
                        }
                    });
                    hooked = true;
                }
            }
        } catch (Throwable t) {
            XposedLog.w(TAG, getPackageName(), "Failed to hook DrmManager.isLegal", t);
        }

        if (!hooked) {
            XposedLog.w(TAG, getPackageName(), "AllowThirdTheme: no DRM verification method hooked");
        }
    }
}
