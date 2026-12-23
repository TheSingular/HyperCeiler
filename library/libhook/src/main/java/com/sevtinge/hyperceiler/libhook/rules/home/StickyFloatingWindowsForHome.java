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
package com.sevtinge.hyperceiler.libhook.rules.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.ref.WeakReference;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class StickyFloatingWindowsForHome extends BaseHook {
    private static final String RECEIVER_FIELD = "hcStickyFloatingReceiver";

    private void unregisterExisting(Object container) {
        Object existing = getAdditionalInstanceField(container, RECEIVER_FIELD);
        if (!(existing instanceof BroadcastReceiver receiver)) {
            return;
        }
        setAdditionalInstanceField(container, RECEIVER_FIELD, null);
        try {
            Context context = (Context) callMethod(container, "getContext");
            if (context != null) {
                context.unregisterReceiver(receiver);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void init() {
        Class<?> recentsContainerClass = findClassIfExists("com.miui.home.recents.views.RecentsContainer");
        if (recentsContainerClass == null) {
            return;
        }

        findAndHookMethod(recentsContainerClass, "onAttachedToWindow", new IMethodHook() {
            @Override
            public void after(HookParam param) {
                Object container = param.getThisObject();
                unregisterExisting(container);
                Context context = (Context) callMethod(container, "getContext");
                if (context == null) {
                    return;
                }
                WeakReference<Object> containerRef = new WeakReference<>(container);
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ctx, Intent intent) {
                        Object target = containerRef.get();
                        if (target == null || intent == null) {
                            return;
                        }
                        try {
                            String pkgName = intent.getStringExtra("package");
                            if (pkgName != null) {
                                callMethod(target, "dismissRecentsToLaunchTargetTaskOrHome", pkgName, true);
                            }
                        } catch (Throwable t) {
                            XposedLog.w(TAG, getPackageName(), t);
                        }
                    }
                };
                context.registerReceiver(
                    receiver,
                    new IntentFilter(ACTION_PREFIX + "dismissRecentsWhenFreeWindowOpen"),
                    Context.RECEIVER_EXPORTED
                );
                setAdditionalInstanceField(container, RECEIVER_FIELD, receiver);
            }
        });

        if (findMethodExactIfExists(recentsContainerClass, "onDetachedFromWindow") != null) {
            findAndHookMethod(recentsContainerClass, "onDetachedFromWindow", new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    unregisterExisting(param.getThisObject());
                }
            });
        }
    }
}
