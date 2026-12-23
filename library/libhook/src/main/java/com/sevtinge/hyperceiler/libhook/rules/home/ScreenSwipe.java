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

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.ViewGroup;

import com.sevtinge.hyperceiler.common.log.AndroidLog;
import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.common.utils.prefs.PrefType;
import com.sevtinge.hyperceiler.common.utils.prefs.PrefsChangeObserver;
import com.sevtinge.hyperceiler.libhook.appbase.systemframework.GlobalActionBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class ScreenSwipe extends BaseHook {

    private static final String PREF_DOWN_SWIPE = "home_gesture_down_swipe";
    private static final String PREF_UP_SWIPE = "home_gesture_up_swipe";
    private static final String PREF_DOWN_SWIPE_2 = "home_gesture_down_swipe2";
    private static final String PREF_UP_SWIPE_2 = "home_gesture_up_swipe2";
    private static final String PREF_DOWN_SWIPE_ACTION = "home_gesture_down_swipe_action";
    private static final String PREF_UP_SWIPE_ACTION = "home_gesture_up_swipe_action";

    private static final int GESTURE_UP = 10;
    private static final int GESTURE_DOWN = 11;

    private volatile int mDownSwipeAction;
    private volatile int mUpSwipeAction;
    private Method mIsInNormalEditingModeMethod;
    private WeakReference<Activity> mObservedActivityRef;
    private PrefsChangeObserver mPrefsObserver;
    private boolean mDownSwipeHooksInstalled;
    private boolean mUpSwipeHooksInstalled;

    @Override
    public void init() {
        mDownSwipeAction = PrefsBridge.getInt(PREF_DOWN_SWIPE_ACTION, 0);
        mUpSwipeAction = PrefsBridge.getInt(PREF_UP_SWIPE_ACTION, 0);

        hookVerticalGesture();
        hookLauncherOnCreate();
        Activity activity = null;
        Class<?> application = findClassIfExists("com.miui.home.launcher.Application");
        if (application != null) {
            try {
                Object launcher = callStaticMethod(application, "getLauncher");
                if (launcher instanceof Activity existing) activity = existing;
            } catch (Throwable ignored) {
            }
        }
        registerPrefsObserver(activity);
        ensureSwipeHooks();
    }

    private synchronized void ensureSwipeHooks() {
        if (mDownSwipeAction > 0 && !mDownSwipeHooksInstalled) {
            hookStatusBarSwipe();
            hookPullDownGesture();
            hookTopSearchEnable();
            mDownSwipeHooksInstalled = true;
        }
        if (mUpSwipeAction > 0 && !mUpSwipeHooksInstalled) {
            hookSlideUpGesture();
            hookUpGlobalSearch();
            mUpSwipeHooksInstalled = true;
        }
    }

    private void hookVerticalGesture() {
        Class<?> workspaceClass = findClass("com.miui.home.launcher.Workspace");
        mIsInNormalEditingModeMethod = findMethodExactIfExists(workspaceClass, "isInNormalEditingMode");
        if (mIsInNormalEditingModeMethod != null) {
            mIsInNormalEditingModeMethod.setAccessible(true);
        }

        findAndHookMethod(workspaceClass, "onVerticalGesture", int.class, MotionEvent.class,
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (isInNormalEditingMode(param.getThisObject())) {
                        return;
                    }

                    int gestureType = (int) param.getArgs()[0];
                    MotionEvent event = (MotionEvent) param.getArgs()[1];
                    int fingerCount = event != null ? event.getPointerCount() : 1;
                    Context context = ((ViewGroup) param.getThisObject()).getContext();

                    String key = getGestureKey(gestureType, fingerCount);
                    if (key != null && GlobalActionBridge.handleAction(context, key)) {
                        param.setResult(true);
                    }
                }
            });
    }

    private boolean isInNormalEditingMode(Object workspace) {
        Method cached = mIsInNormalEditingModeMethod;
        if (cached != null) {
            try {
                return Boolean.TRUE.equals(cached.invoke(workspace));
            } catch (Throwable ignored) {
            }
        }
        return Boolean.TRUE.equals(callMethod(workspace, "isInNormalEditingMode"));
    }

    private String getGestureKey(int gestureType, int fingerCount) {
        if (gestureType == GESTURE_DOWN) {
            return fingerCount == 2 ? PREF_DOWN_SWIPE_2 : PREF_DOWN_SWIPE;
        } else if (gestureType == GESTURE_UP) {
            return fingerCount == 2 ? PREF_UP_SWIPE_2 : PREF_UP_SWIPE;
        }
        return null;
    }

    private void hookLauncherOnCreate() {
        findAndHookMethod("com.miui.home.launcher.Launcher",
            "onCreate", Bundle.class,
            new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    registerPrefsObserver((Activity) param.getThisObject());
                }
            });
        findAndHookMethod("com.miui.home.launcher.Launcher", "onDestroy", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                Activity observed = mObservedActivityRef != null ? mObservedActivityRef.get() : null;
                if (param.getThisObject() == observed) {
                    unregisterPrefsObserver();
                }
            }
        });
    }

    private void registerPrefsObserver(Activity activity) {
        Activity observed = mObservedActivityRef != null ? mObservedActivityRef.get() : null;
        if (activity == null || activity.isDestroyed() || activity == observed) return;
        unregisterPrefsObserver();
        Handler handler = (Handler) getObjectField(activity, "mHandler");
        mPrefsObserver = new PrefsChangeObserver(activity, handler) {
            @Override
            public void onChange(PrefType type, Uri uri, String name, Object def) {
                if (name == null) return;
                String prefName = name.startsWith("prefs_key_") ? name.substring("prefs_key_".length()) : name;
                if (!prefName.startsWith(PREF_DOWN_SWIPE) && !prefName.startsWith(PREF_UP_SWIPE)) return;
                try {
                    updatePrefsMap(prefName, type);
                    if (PREF_DOWN_SWIPE_ACTION.equals(prefName)) {
                        mDownSwipeAction = PrefsBridge.getInt(PREF_DOWN_SWIPE_ACTION, 0);
                    } else if (PREF_UP_SWIPE_ACTION.equals(prefName)) {
                        mUpSwipeAction = PrefsBridge.getInt(PREF_UP_SWIPE_ACTION, 0);
                    }
                    ensureSwipeHooks();
                } catch (Throwable t) {
                    AndroidLog.d(TAG, "setAction", t);
                }
            }
        };
        mObservedActivityRef = new WeakReference<>(activity);
    }

    private void unregisterPrefsObserver() {
        PrefsChangeObserver observer = mPrefsObserver;
        Activity observed = mObservedActivityRef != null ? mObservedActivityRef.get() : null;
        if (observer != null) {
            if (observed != null) {
                try {
                    observed.getContentResolver().unregisterContentObserver(observer);
                } catch (Throwable ignored) {
                }
            }
            try {
                SharedPreferences prefs = PrefsBridge.getSharedPreferences();
                if (prefs != null) {
                    prefs.unregisterOnSharedPreferenceChangeListener(observer);
                }
            } catch (Throwable ignored) {
            }
        }
        mPrefsObserver = null;
        mObservedActivityRef = null;
    }

    private void updatePrefsMap(String name, PrefType type) {
        PrefsBridge.removeHookCache(name);
        Object value = switch (type) {
            case String -> PrefsBridge.getString(name, "");
            case Integer -> PrefsBridge.getInt(name, 1);
            case Boolean -> PrefsBridge.getBoolean(name, false);
            default -> null;
        };
        if (value != null) {
            PrefsBridge.putHookCache(name, value);
        }
    }

    private void hookStatusBarSwipe() {
        findAndHookMethod("com.miui.home.launcher.uioverrides.StatusBarSwipeController",
            "canInterceptTouch", MotionEvent.class,
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (mDownSwipeAction > 0) {
                        param.setResult(false);
                    }
                }
            });
    }

    private void hookPullDownGesture() {
        findAndHookMethod("com.miui.home.launcher.allapps.LauncherMode",
            "getPullDownGesture", Context.class,
            new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    if (mDownSwipeAction > 1) {
                        param.setResult("no_action");
                    }
                }
            });
    }

    private void hookTopSearchEnable() {
        findAndHookMethod("com.miui.home.launcher.search.SearchEdgeLayout",
            "isTopSearchEnable",
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (mDownSwipeAction > 0) {
                        param.setResult(false);
                    }
                }
            });
    }

    private void hookSlideUpGesture() {
        findAndHookMethod("com.miui.home.launcher.allapps.LauncherMode",
            "getSlideUpGesture", Context.class,
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (mUpSwipeAction > 0) {
                        param.setResult("no_action");
                    }
                }
            });
    }

    private void hookUpGlobalSearch() {
        boolean hooked = tryHookGlobalSearchEnable();

        if (hooked) {
            hookBottomGlobalSearchEnable();
            hookGlobalSearchBottomEffect();
        } else {
            boolean fallbackHooked = tryHookAllowedSlidingUp();
            if (!fallbackHooked && "com.miui.home".equals(getPackageName())) {
                XposedLog.i(TAG, getPackageName(), "Cannot disable swipe up search");
            }
        }
    }

    private boolean tryHookGlobalSearchEnable() {
        try {
            findAndHookMethod("com.miui.home.launcher.DeviceConfig",
                "isGlobalSearchEnable", Context.class,
                new IMethodHook() {
                    @Override
                    public void before(HookParam param) {
                        if (mUpSwipeAction > 0) {
                            param.setResult(false);
                        }
                    }
                });
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void hookBottomGlobalSearchEnable() {
        findAndHookMethod("com.miui.home.launcher.search.SearchEdgeLayout",
            "isBottomGlobalSearchEnable",
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (mUpSwipeAction > 0) {
                        param.setResult(false);
                    }
                }
            });
    }

    private void hookGlobalSearchBottomEffect() {
        findAndHookMethod("com.miui.home.launcher.DeviceConfig",
            "isGlobalSearchBottomEffectEnable", Context.class,
            new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    if (mUpSwipeAction > 0) {
                        param.setResult(false);
                    }
                }
            });
    }

    private boolean tryHookAllowedSlidingUp() {
        try {
            findAndHookMethod("com.miui.home.launcher.DeviceConfig",
                "allowedSlidingUpToStartGolbalSearch", Context.class,
                new IMethodHook() {
                    @Override
                    public void before(HookParam param) {
                        if (mUpSwipeAction > 0) {
                            param.setResult(false);
                        }
                    }
                });
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
