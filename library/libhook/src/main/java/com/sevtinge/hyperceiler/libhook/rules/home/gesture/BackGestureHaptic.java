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
package com.sevtinge.hyperceiler.libhook.rules.home.gesture;

import android.os.Handler;
import android.view.KeyEvent;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

// https://github.com/HowieHChen/XiaomiHelper/blob/fb2462aa819eed36b6b8875c85f9cb0887eb1ccd/app/src/main/kotlin/dev/lackluster/mihelper/hook/rules/miuihome/gesture/BackGestureHaptic.kt
public class BackGestureHaptic extends BaseHook {

    private static final String TIME_OUT_BLOCKER_KEY = "BLOCKER_ID_FOR_HAPTIC_GESTURE_BACK";

    private static final String[] HAPTIC_V2_CLASSES = {
        "com.miui.home.launcher.common.HapticFeedbackCompatV2",
        "com.miui.home.common.hapticfeedback.HapticFeedbackCompatV2"
    };
    private static final String[] HAPTIC_LINEAR_CLASSES = {
        "com.miui.home.launcher.common.HapticFeedbackCompatLinear",
        "com.miui.home.common.hapticfeedback.HapticFeedbackCompatLinear"
    };
    private static final String[] HAPTIC_NORMAL_CLASSES = {
        "com.miui.home.launcher.common.HapticFeedbackCompatNormal",
        "com.miui.home.common.hapticfeedback.HapticFeedbackCompatNormal"
    };
    private static final String[] BACKGROUND_THREAD_CLASSES = {
        "com.miui.home.launcher.common.BackgroundThread",
        "com.miui.home.common.multithread.BackgroundThread"
    };
    private static final String[] TIME_OUT_BLOCKER_CLASSES = {
        "com.miui.home.recents.util.TimeOutBlocker",
        "com.miui.home.common.utils.TimeOutBlocker"
    };
    private static final String[] EXT_HAPTIC_METHODS = {
        "performExtHapticFeedback",
        "performExtHapticFeedbackAsync",
        "lambda$performExtHapticFeedbackAsync$0"
    };

    private volatile Method mGetHandlerMethod;
    private volatile Method mStartCountDownMethod;
    private volatile Method mIsBlockedMethod;
    private volatile boolean mBlockerResolved;
    private volatile Field mHapticHelperField;
    private volatile Method mPerformExtHapticMethod;
    private volatile boolean mHapticMethodResolved;

    @Override
    public void init() {
        int mode = PrefsBridge.getStringAsInt("home_gesture_back_haptic", 0);
        if (mode == 1) {
            initEnhancedMode();
        } else if (mode == 2) {
            initDisabledMode();
        }
    }

    private void initEnhancedMode() {
        Class<?> hapticFeedbackCompatV2 = findFirstClass(HAPTIC_V2_CLASSES);
        if (hapticFeedbackCompatV2 == null) {
            return;
        }
        resolveBlockerMethods();

        hookNoArgMethods(hapticFeedbackCompatV2, "performGestureReadyBack", new IMethodHook() {
            @Override
            public void after(HookParam param) {
                startTimeOutBlocker();
            }
        });

        hookNoArgMethods(hapticFeedbackCompatV2, "performGestureBackHandUp", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                if (isTimeOutBlocked()) {
                    param.setResult(null);
                }
            }
        });

        hookLambdaMethods(hapticFeedbackCompatV2, "performGestureReadyBack", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                performGestureHaptic(param.getThisObject(), 0);
                param.setResult(null);
            }
        });

        hookLambdaMethods(hapticFeedbackCompatV2, "performGestureBackHandUp", new IMethodHook() {
            @Override
            public void before(HookParam param) {
                performGestureHaptic(param.getThisObject(), 1);
                param.setResult(null);
            }
        });

        Class<?> gestureStubViewClass = findClassIfExists("com.miui.home.recents.GestureStubView");
        if (gestureStubViewClass != null) {
            for (Method method : gestureStubViewClass.getDeclaredMethods()) {
                String name = method.getName();
                Class<?>[] parameterTypes = method.getParameterTypes();
                // OS2: injectKeyEvent(int keyCode, boolean doFeedBack) gates shockByBackGesture()
                if ("injectKeyEvent".equals(name)
                    && parameterTypes.length == 2
                    && parameterTypes[0] == int.class
                    && parameterTypes[1] == boolean.class) {
                    method.setAccessible(true);
                    hookMethod(method, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            Object[] args = param.getArgs();
                            if (args.length >= 2 && args[0] instanceof Integer keyCode && keyCode == KeyEvent.KEYCODE_BACK) {
                                args[1] = true;
                            }
                        }
                    });
                } else if ("injectBackKeyEvent".equals(name)
                    && parameterTypes.length == 1
                    && parameterTypes[0] == boolean.class) {
                    // OS3 fallback: injectBackKeyEvent(boolean doFeedBack)
                    method.setAccessible(true);
                    hookMethod(method, new IMethodHook() {
                        @Override
                        public void before(HookParam param) {
                            param.getArgs()[0] = true;
                        }
                    });
                }
            }
        }
    }

    private void initDisabledMode() {
        IMethodHook disabledHook = new IMethodHook() {
            @Override
            public void before(HookParam param) {
                param.setResult(null);
            }
        };

        String[][] candidateGroups = {
            HAPTIC_LINEAR_CLASSES,
            HAPTIC_NORMAL_CLASSES,
            HAPTIC_V2_CLASSES
        };

        for (String[] candidates : candidateGroups) {
            Class<?> hapticClass = findFirstClass(candidates);
            if (hapticClass == null) {
                continue;
            }
            hookNoArgMethods(hapticClass, "performGestureReadyBack", disabledHook);
            hookNoArgMethods(hapticClass, "performGestureBackHandUp", disabledHook);
        }
    }

    private void resolveBlockerMethods() {
        if (mBlockerResolved) {
            return;
        }
        Class<?> backgroundThreadClass = findFirstClass(BACKGROUND_THREAD_CLASSES);
        Class<?> timeOutBlockerClass = findFirstClass(TIME_OUT_BLOCKER_CLASSES);
        if (backgroundThreadClass != null) {
            Method getHandler = findMethodExactIfExists(backgroundThreadClass, "getHandler");
            if (getHandler != null) {
                getHandler.setAccessible(true);
                mGetHandlerMethod = getHandler;
            }
        }
        if (timeOutBlockerClass != null) {
            Method startCountDown = findMethodExactIfExists(timeOutBlockerClass, "startCountDown", Handler.class, long.class, String.class);
            if (startCountDown != null) {
                startCountDown.setAccessible(true);
                mStartCountDownMethod = startCountDown;
            }
            Method isBlocked = findMethodExactIfExists(timeOutBlockerClass, "isBlocked", String.class);
            if (isBlocked != null) {
                isBlocked.setAccessible(true);
                mIsBlockedMethod = isBlocked;
            }
        }
        mBlockerResolved = true;
    }

    private void startTimeOutBlocker() {
        try {
            resolveBlockerMethods();
            Method getHandler = mGetHandlerMethod;
            Method startCountDown = mStartCountDownMethod;
            if (getHandler == null || startCountDown == null) {
                return;
            }
            Object handler = getHandler.invoke(null);
            if (handler != null) {
                startCountDown.invoke(null, handler, 140L, TIME_OUT_BLOCKER_KEY);
            }
        } catch (Throwable throwable) {
            XposedLog.w(TAG, getPackageName(), "start back gesture haptic blocker failed", throwable);
        }
    }

    private boolean isTimeOutBlocked() {
        try {
            resolveBlockerMethods();
            Method isBlocked = mIsBlockedMethod;
            if (isBlocked == null) {
                return false;
            }
            Object blocked = isBlocked.invoke(null, TIME_OUT_BLOCKER_KEY);
            return blocked instanceof Boolean && (Boolean) blocked;
        } catch (Throwable throwable) {
            XposedLog.w(TAG, getPackageName(), "check back gesture haptic blocker failed", throwable);
            return false;
        }
    }

    private void performGestureHaptic(Object target, int effectId) {
        if (target == null) {
            return;
        }
        try {
            Field helperField = mHapticHelperField;
            if (helperField == null) {
                helperField = resolveField(target.getClass(), "mHapticHelper");
                if (helperField == null) {
                    return;
                }
                mHapticHelperField = helperField;
            }
            Object hapticHelper = helperField.get(target);
            if (hapticHelper == null) {
                return;
            }
            Method method = resolvePerformExtHapticMethod(hapticHelper.getClass());
            if (method == null) {
                return;
            }
            method.invoke(hapticHelper, effectId);
        } catch (Throwable throwable) {
            XposedLog.w(TAG, getPackageName(), "perform back gesture haptic feedback failed", throwable);
        }
    }

    private Method resolvePerformExtHapticMethod(Class<?> helperClass) {
        if (mHapticMethodResolved) {
            return mPerformExtHapticMethod;
        }
        for (String methodName : EXT_HAPTIC_METHODS) {
            Method method = findMethodExactIfExists(helperClass, methodName, int.class);
            if (method != null) {
                method.setAccessible(true);
                mPerformExtHapticMethod = method;
                break;
            }
        }
        mHapticMethodResolved = true;
        return mPerformExtHapticMethod;
    }

    private Class<?> findFirstClass(String[] classNames) {
        for (String className : classNames) {
            Class<?> clazz = findClassIfExists(className);
            if (clazz != null) {
                return clazz;
            }
        }
        return null;
    }

    private static Field resolveField(Class<?> clazz, String fieldName) {
        Class<?> cur = clazz;
        while (cur != null && cur != Object.class) {
            try {
                Field field = cur.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    private void hookNoArgMethods(Class<?> targetClass, String methodName, IMethodHook callback) {
        for (Method method : targetClass.getDeclaredMethods()) {
            if (!methodName.equals(method.getName()) || method.getParameterCount() != 0) {
                continue;
            }
            method.setAccessible(true);
            hookMethod(method, callback);
        }
    }

    private void hookLambdaMethods(Class<?> targetClass, String methodTag, IMethodHook callback) {
        for (Method method : targetClass.getDeclaredMethods()) {
            String methodName = method.getName();
            if (!methodName.startsWith("lambda") || !methodName.contains(methodTag)) {
                continue;
            }
            method.setAccessible(true);
            hookMethod(method, callback);
        }
    }
}
