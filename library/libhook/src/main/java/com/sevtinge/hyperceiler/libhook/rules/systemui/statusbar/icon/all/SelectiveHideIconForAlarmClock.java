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
package com.sevtinge.hyperceiler.libhook.rules.systemui.statusbar.icon.all;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Objects;
import java.util.TimeZone;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;

public class SelectiveHideIconForAlarmClock extends BaseHook {

    private static final String STATE_POLICY = "SelectiveHideIconForAlarmClock.policy";
    private static final String STATE_CONTEXT = "SelectiveHideIconForAlarmClock.context";
    private static final String STATE_ALARM_STATE = "SelectiveHideIconForAlarmClock.alarmState";
    private volatile boolean lastAlarmState = false;
    private Context mRegisteredContext;
    private ContentObserver mAlarmObserver;
    private BroadcastReceiver mTimeReceiver;

    @Override
    public void init() {
        registerHotReloadCleanup(this::unregisterListeners);
        Boolean restoredAlarmState = getHotReloadRuntimeState(STATE_ALARM_STATE, Boolean.class);
        if (restoredAlarmState != null) {
            lastAlarmState = restoredAlarmState;
        }
        Object restoredPolicy = getHotReloadRuntimeState(STATE_POLICY, Object.class);
        Context restoredContext = getHotReloadRuntimeState(STATE_CONTEXT, Context.class);
        if (restoredPolicy != null && restoredContext != null) {
            setupPolicy(restoredPolicy, restoredContext);
        }

        Class<?> miuiPolicy = findClassIfExists("com.android.systemui.statusbar.phone.MiuiPhoneStatusBarPolicy");
        if (miuiPolicy != null) {
            hookAllConstructors(miuiPolicy, new ConstructorHook());
            Method destroyMethod = findMethodExactIfExists(miuiPolicy, "destroy");
            if (destroyMethod == null) {
                destroyMethod = findMethodExactIfExists(miuiPolicy, "onDestroy");
            }
            if (destroyMethod != null) {
                hookMethod(destroyMethod, new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        unregisterListeners();
                    }
                });
            }
        }

        Method alarmChangedMethod = findAlarmChangedMethod();
        if (alarmChangedMethod != null) {
            hookMethod(alarmChangedMethod, new AlarmChangedHook());
        } else {
            XposedLog.w(TAG, getPackageName(), "Could not locate onAlarmChanged(boolean) callback on PhoneStatusBarPolicy");
        }
    }

    private Method findAlarmChangedMethod() {
        String[] baseNames = {
            "com.android.systemui.statusbar.phone.PhoneStatusBarPolicy",
            "com.android.systemui.statusbar.phone.MiuiPhoneStatusBarPolicy"
        };
        // Fast path: check historical index $4 first
        Class<?> defaultInner = findClassIfExists(baseNames[0] + "$4");
        if (defaultInner != null) {
            Method m = findMethodExactIfExists(defaultInner, "onAlarmChanged", boolean.class);
            if (m != null) return m;
        }
        // Scan inner classes dynamically in case anonymous class index shifts across OS updates
        for (String baseName : baseNames) {
            Class<?> baseCls = findClassIfExists(baseName);
            if (baseCls != null) {
                Method direct = findMethodExactIfExists(baseCls, "onAlarmChanged", boolean.class);
                if (direct != null) return direct;
            }
            for (int i = 1; i <= 20; i++) {
                if (i == 4 && baseName.equals(baseNames[0])) continue;
                Class<?> inner = findClassIfExists(baseName + "$" + i);
                if (inner == null) continue;
                Method m = findMethodExactIfExists(inner, "onAlarmChanged", boolean.class);
                if (m != null) return m;
            }
        }
        return null;
    }

    private synchronized void unregisterListeners() {
        Context ctx = mRegisteredContext;
        if (ctx != null) {
            if (mAlarmObserver != null) {
                try {
                    ctx.getContentResolver().unregisterContentObserver(mAlarmObserver);
                } catch (Throwable ignored) {
                }
            }
            if (mTimeReceiver != null) {
                try {
                    ctx.unregisterReceiver(mTimeReceiver);
                } catch (Throwable ignored) {
                }
            }
        }
        mAlarmObserver = null;
        mTimeReceiver = null;
        mRegisteredContext = null;
    }

    private class ConstructorHook implements IMethodHook {
        @Override
        public void after(HookParam param) {
            Object policy = param.getThisObject();
            Context context = (Context) getObjectField(policy, "mContext");
            if (context == null) return;

            if (findFieldIfExists(policy.getClass(), "mHasAlarm") != null) {
                lastAlarmState = getBooleanField(policy, "mHasAlarm");
                putHotReloadRuntimeState(STATE_ALARM_STATE, lastAlarmState);
            }

            setupPolicy(policy, context);
        }
    }

    private class AlarmChangedHook implements IMethodHook {
        @Override
        public void after(HookParam param) {
            Object thisObj = param.getThisObject();
            Object policy = findFieldIfExists(thisObj.getClass(), "this$0") != null
                ? getObjectField(thisObj, "this$0")
                : thisObj;
            if (policy == null) return;
            lastAlarmState = findFieldIfExists(policy.getClass(), "mHasAlarm") != null
                ? getBooleanField(policy, "mHasAlarm")
                : (boolean) param.getArgs()[0];
            putHotReloadRuntimeState(STATE_ALARM_STATE, lastAlarmState);
            updateAlarmVisibility(policy, lastAlarmState);
        }
    }

    private void setupPolicy(Object policy, Context context) {
        if (policy == null || context == null) return;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        initAlarmTime(policy, appContext);
        registerListeners(policy, appContext);
        putHotReloadRuntimeState(STATE_POLICY, policy);
        putHotReloadRuntimeState(STATE_CONTEXT, appContext);
    }

    private void initAlarmTime(Object policy, Context context) {
        setAdditionalInstanceField(policy, "mNextAlarmTime", getNextMIUIAlarmTime(context));
    }

    private void registerListeners(Object policy, Context appContext) {
        synchronized (this) {
            unregisterListeners();
            WeakReference<Object> policyRef = new WeakReference<>(policy);

            ContentObserver observer = new ContentObserver(new Handler(appContext.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (selfChange) return;
                    Object p = policyRef.get();
                    if (p == null) {
                        unregisterListeners();
                        return;
                    }
                    setAdditionalInstanceField(p, "mNextAlarmTime", getNextMIUIAlarmTime(appContext));
                    updateAlarmVisibility(p, lastAlarmState);
                }
            };
            appContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor("next_alarm_clock_formatted"), false, observer);

            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            filter.addAction(Intent.ACTION_LOCALE_CHANGED);
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    Object p = policyRef.get();
                    if (p == null) {
                        unregisterListeners();
                        return;
                    }
                    if (intent != null && !Intent.ACTION_TIME_TICK.equals(intent.getAction())) {
                        setAdditionalInstanceField(p, "mNextAlarmTime", getNextMIUIAlarmTime(appContext));
                    }
                    updateAlarmVisibility(p, lastAlarmState);
                }
            };
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);

            mRegisteredContext = appContext;
            mAlarmObserver = observer;
            mTimeReceiver = receiver;
        }
    }

    private void updateAlarmVisibility(Object policy, boolean hasAlarm) {
        try {
            Object iconController = getObjectField(policy, "mIconController");

            if (!hasAlarm) {
                callMethod(iconController, "setIconVisibility", "alarm_clock", false);
                return;
            }

            Context context = (Context) getObjectField(policy, "mContext");
            long nextAlarmTime = getNextAlarmTime(policy, context);
            boolean shouldShow = shouldShowAlarmIcon(nextAlarmTime);

            callMethod(iconController, "setIconVisibility", "alarm_clock", shouldShow);
        } catch (Throwable t) {
            XposedLog.e(TAG, getPackageName(), "updateAlarmVisibility failed", t);
        }
    }

    private long getNextAlarmTime(Object policy, Context context) {
        try {
            Object stored = getAdditionalInstanceField(policy, "mNextAlarmTime");
            long nextTime = stored instanceof Long ? (Long) stored : 0L;
            if (nextTime > 0L) {
                return nextTime;
            }
        } catch (Throwable ignored) {
        }
        long miuiTime = getNextMIUIAlarmTime(context);
        if (miuiTime > 0L) {
            setAdditionalInstanceField(policy, "mNextAlarmTime", miuiTime);
            return miuiTime;
        }
        return getNextStockAlarmTime(context);
    }

    private boolean shouldShowAlarmIcon(long nextAlarmTime) {
        if (nextAlarmTime <= 0L) return false;

        long diffMSec = nextAlarmTime - System.currentTimeMillis();
        if (diffMSec < 0) diffMSec += 7 * 24 * 60 * 60 * 1000L;

        float diffHours = (diffMSec - 59 * 1000) / (1000f * 60f * 60f);
        int thresholdHours = PrefsBridge.getInt("system_ui_status_bar_icon_alarm_clock_n", 0);

        return diffHours <= thresholdHours;
    }

    private long getNextMIUIAlarmTime(Context context) {
        String nextAlarm = Settings.System.getString(context.getContentResolver(), "next_alarm_clock_formatted");
        if (TextUtils.isEmpty(nextAlarm)) return 0;

        try {
            return parseMIUIAlarmString(context, nextAlarm);
        } catch (Throwable t) {
            XposedLog.e(TAG, getPackageName(), "Parse MIUI alarm failed", t);
            return 0;
        }
    }

    private long parseMIUIAlarmString(Context context, String alarmStr) throws Exception {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        String pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),
            DateFormat.is24HourFormat(context) ? "EHm" : "Ehma");

        SimpleDateFormat dateFormat = new SimpleDateFormat(pattern, Locale.getDefault());
        dateFormat.setTimeZone(utc);

        long nextTimePart = Objects.requireNonNull(dateFormat.parse(alarmStr)).getTime();

        Calendar utcCal = Calendar.getInstance(utc);
        utcCal.setFirstDayOfWeek(Calendar.MONDAY);
        utcCal.setTimeInMillis(nextTimePart);

        int targetDay = utcCal.get(Calendar.DAY_OF_WEEK);
        int targetHour = utcCal.get(Calendar.HOUR_OF_DAY);
        int targetMinute = utcCal.get(Calendar.MINUTE);

        Calendar localCal = Calendar.getInstance();
        int dayDiff = targetDay - localCal.get(Calendar.DAY_OF_WEEK);
        if (dayDiff < 0) dayDiff += 7;

        localCal.add(Calendar.DAY_OF_MONTH, dayDiff);
        localCal.set(Calendar.HOUR_OF_DAY, targetHour);
        localCal.set(Calendar.MINUTE, targetMinute);
        localCal.clear(Calendar.SECOND);
        localCal.clear(Calendar.MILLISECOND);

        return localCal.getTimeInMillis();
    }

    private long getNextStockAlarmTime(Context context) {
        AlarmManager alarmMgr = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmMgr == null) return 0;

        AlarmManager.AlarmClockInfo alarmInfo = alarmMgr.getNextAlarmClock();
        return alarmInfo == null ? 0 : alarmInfo.getTriggerTime();
    }
}
