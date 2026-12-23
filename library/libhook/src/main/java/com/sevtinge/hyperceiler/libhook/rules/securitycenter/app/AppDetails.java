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
package com.sevtinge.hyperceiler.libhook.rules.securitycenter.app;

import static com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool.getModuleRes;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.widget.Toast;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.R;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import io.github.lingqiqi5211.ezhooktool.core.java.Fields;
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class AppDetails extends BaseHook {

    private Class<?> mAmAppInfoCls;
    private Class<?> mFragmentCls;
    private volatile WeakReference<Object> mSupportFragmentRef = new WeakReference<>(null);
    private volatile WeakReference<Activity> mCurrentActivityRef = new WeakReference<>(null);
    private volatile PackageInfo mLastPackageInfo;
    private final Set<Method> mHookedAddPrefMethods = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<Class<?>> mHookedFragmentClickClasses = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    public void init() {
        initClasses();
        if (mAmAppInfoCls == null) {
            XposedLog.e(TAG, getPackageName(), "Cannot find activity class!");
            return;
        }

        if (!isOldMethodFound()) {
            hookAppDetailsActivity();
        }
    }

    /**
     * 初始化类引用
     */
    private void initClasses() {
        mAmAppInfoCls = findClassIfExists("com.miui.appmanager.AMAppInfomationActivity");
        mFragmentCls = findClassIfExists("androidx.fragment.app.Fragment");

        if (mFragmentCls != null) {
            hookFragmentConstructor();
        }
    }

    /**
     * 检查是否存在旧方法
     */
    private boolean isOldMethodFound() {
        for (Member method : mAmAppInfoCls.getDeclaredMethods()) {
            if (method.getName().equals("onLoadFinished")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hook Fragment 构造函数
     */
    private void hookFragmentConstructor() {
        findAndHookConstructor(mFragmentCls, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                Field piField = findFirstFieldByExactTypeOrNull(
                    param.getThisObject().getClass(), PackageInfo.class);
                if (piField != null) {
                    mSupportFragmentRef = new WeakReference<>(param.getThisObject());
                }
            }
        });
    }

    /**
     * Hook 应用详情 Activity 的 onCreate
     */
    private void hookAppDetailsActivity() {
        findAndHookMethod(mAmAppInfoCls, "onCreate", Bundle.class, new IMethodHook() {
            @Override
            public void after(HookParam param) {
                WeakReference<Activity> actRef = new WeakReference<>((Activity) param.getThisObject());
                Handler handler = new Handler(Looper.getMainLooper());
                handler.post(() -> {
                    Activity act = actRef.get();
                    if (act != null && !act.isFinishing() && !act.isDestroyed()) {
                        handleActivityCreated(act);
                    }
                });
            }
        });
    }

    /**
     * 处理 Activity 创建后的逻辑
     */
    private void handleActivityCreated(Activity act) {
        try {
            mCurrentActivityRef = new WeakReference<>(act);
            Object fragment = findFragment(act);
            if (fragment == null) {
                XposedLog.i(TAG, getPackageName(), "Unable to find fragment");
                return;
            }

            Resources modRes = getModuleRes(act);
            PackageInfo pkgInfo = initPackageInfo(fragment);
            if (pkgInfo == null) {
                XposedLog.i(TAG, getPackageName(),
                    "Unable to find field/class/method in SecurityCenter to hook");
                return;
            }

            Method addPrefMethod = getAddPreferenceMethod(fragment);
            if (addPrefMethod == null) {
                return;
            }

            hookAddPreferenceMethodOnce(addPrefMethod);
            addCustomPreferences(addPrefMethod, fragment, modRes, pkgInfo);
            hookPreferenceTreeClickOnce(fragment.getClass());
        } catch (Throwable t) {
            XposedLog.w(TAG, getPackageName(), "handleActivityCreated error", t);
        }
    }

    /**
     * 查找 Fragment
     */
    private Object findFragment(Activity act) {
        Object contentFrag = act.getFragmentManager().findFragmentById(android.R.id.content);
        return contentFrag != null ? contentFrag : mSupportFragmentRef.get();
    }

    /**
     * 初始化 PackageInfo
     */
    private PackageInfo initPackageInfo(Object fragment) throws IllegalAccessException {
        Field piField = findFirstFieldByExactTypeOrNull(
            fragment.getClass(), PackageInfo.class);
        if (piField == null) {
            return null;
        }
        piField.setAccessible(true);
        PackageInfo info = (PackageInfo) piField.get(fragment);
        if (info != null) {
            mLastPackageInfo = info;
        }
        return info;
    }

    private static Field findFirstFieldByExactTypeOrNull(Class<?> clazz, Class<?> type) {
        if (clazz == null || type == null) {
            return null;
        }
        return Fields.find(clazz).filterByType(type).firstOrNull();
    }

    /**
     * 获取添加偏好设置的方法
     */
    private Method getAddPreferenceMethod(Object fragment) {
        Method[] addPrefMethods = com.sevtinge.hyperceiler.libhook.base.BaseHook.findMethodsByExactParameters(
            fragment.getClass(), void.class, String.class, String.class, String.class);

        if (addPrefMethods.length == 0) {
            return null;
        }

        addPrefMethods[0].setAccessible(true);
        return addPrefMethods[0];
    }

    /**
     * Hook 添加偏好设置方法 - 替换 noClickTextPreference 为 TextPreference（每个方法仅 Hook 一次）
     */
    private void hookAddPreferenceMethodOnce(Method addPrefMethod) {
        if (!mHookedAddPrefMethods.add(addPrefMethod)) {
            return;
        }
        com.sevtinge.hyperceiler.libhook.base.BaseHook.hookMethod(addPrefMethod, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                param.setResult(null);

                Object thiz = param.getThisObject();
                ClassLoader cl = thiz.getClass().getClassLoader();

                try {
                    // 获取 Context
                    Context ctx = getContextFromPreferenceManager(thiz);
                    if (ctx == null) {
                        XposedLog.e(TAG, "Cannot find Context from PreferenceManager!");
                        return;
                    }

                    // 创建 TextPreference
                    Object textPref = createTextPreference(ctx, cl, param.getArgs());

                    // 添加到 PreferenceCategory
                    addPreferenceToCategory(thiz, cl, textPref);

                } catch (Throwable t) {
                    XposedLog.e(TAG, "Error in hookAddPreferenceMethod", t);
                }
            }
        });
    }

    /**
     * 从 PreferenceManager 获取 Context
     */
    private Context getContextFromPreferenceManager(Object thiz) {
        Object prefManager = com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(thiz, "getPreferenceManager");
        Method[] ctxMethods = com.sevtinge.hyperceiler.libhook.base.BaseHook.findMethodsByExactParameters(
            prefManager.getClass(), Context.class);

        if (ctxMethods.length == 0) {
            return null;
        }

        return (Context) com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(prefManager, ctxMethods[0].getName());
    }

    /**
     * 创建 TextPreference
     */
    private Object createTextPreference(Context ctx, ClassLoader cl, Object[] args) {
        Class<?> textPrefCls = com.sevtinge.hyperceiler.libhook.base.BaseHook.findClass("miuix.preference.TextPreference", cl);
        Object textPref = com.sevtinge.hyperceiler.libhook.base.BaseHook.newInstance(textPrefCls, ctx);

        com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(textPref, "setKey", args[0]);
        com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(textPref, "setTitle", args[1]);
        com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(textPref, "setText", args[2]);

        return textPref;
    }

    /**
     * 添加 Preference 到 Category
     */
    private void addPreferenceToCategory(Object thiz, ClassLoader cl, Object textPref) throws Exception {
        Field prefField = findFirstFieldByExactTypeOrNull(
            thiz.getClass(),
            findClassIfExists("androidx.preference.PreferenceCategory", cl)
        );

        if (prefField == null) {
            XposedLog.e(TAG, "Cannot find PreferenceCategory field!");
            return;
        }

        prefField.setAccessible(true);
        Object prefGroup = prefField.get(thiz);
        if (prefGroup != null) {
            com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(prefGroup, "addPreference", textPref);
        }
    }

    /**
     * 添加自定义偏好设置项
     */
    private void addCustomPreferences(Method addPrefMethod, Object fragment, Resources modRes, PackageInfo pkgInfo) throws Exception {
        Handler handler = new Handler(Looper.getMainLooper());

        // 立即添加的项
        addPrefMethod.invoke(fragment, "apk_versioncode",
            modRes.getString(R.string.app_details_apk_version_code),
            String.valueOf(pkgInfo.getLongVersionCode()));

        addPrefMethod.invoke(fragment, "app_uid",
            modRes.getString(R.string.app_details_app_uid),
            String.valueOf(pkgInfo.applicationInfo.uid));

        addPrefMethod.invoke(fragment, "data_path",
            modRes.getString(R.string.app_details_data_path),
            pkgInfo.applicationInfo.dataDir);

        addPrefMethod.invoke(fragment, "apk_filename",
            modRes.getString(R.string.app_details_apk_file),
            pkgInfo.applicationInfo.sourceDir);

        addPrefMethod.invoke(fragment, "min_sdk",
            modRes.getString(R.string.app_details_min_sdk),
            String.valueOf(pkgInfo.applicationInfo.minSdkVersion));

        addPrefMethod.invoke(fragment, "target_sdk",
            modRes.getString(R.string.app_details_sdk),
            String.valueOf(pkgInfo.applicationInfo.targetSdkVersion));

        // 延迟添加的项
        WeakReference<Object> fragmentRef = new WeakReference<>(fragment);
        handler.post(() -> {
            Object frag = fragmentRef.get();
            if (frag == null) return;
            try {
                addPrefMethod.invoke(frag, "open_in_market",
                    modRes.getString(R.string.app_details_playstore), "");
                addPrefMethod.invoke(frag, "open_in_app",
                    modRes.getString(R.string.app_details_launch), "");
            } catch (Throwable t) {
                XposedLog.w(TAG, getPackageName(), "addCustomPreferences error", t);
            }
        });
    }

    /**
     * Hook 偏好设置树点击事件（每个 Fragment 类仅 Hook 一次，不强引用 Activity）
     */
    private void hookPreferenceTreeClickOnce(Class<?> fragmentClass) {
        if (!mHookedFragmentClickClasses.add(fragmentClass)) {
            return;
        }
        hookAllMethods(fragmentClass, "onPreferenceTreeClick", new IMethodHook() {
            @SuppressLint("DiscouragedApi")
            @Override
            public void before(HookParam param) {
                Object fragment = param.getThisObject();
                Activity act = resolveActivity(fragment);
                if (act == null || act.isFinishing() || act.isDestroyed()) {
                    return;
                }
                PackageInfo pkgInfo = resolvePackageInfo(fragment);
                if (pkgInfo == null) {
                    return;
                }
                Object prefArg = param.getArgs().length > 0 ? param.getArgs()[0] : null;
                if (prefArg == null) {
                    return;
                }
                String key = (String) com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(prefArg, "getKey");
                if (key == null) {
                    return;
                }
                CharSequence titleCs = (CharSequence) com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(prefArg, "getTitle");
                String title = titleCs != null ? titleCs.toString() : "";

                Resources modRes = getModuleRes(act);
                handlePreferenceClick(key, title, act, modRes, pkgInfo, param);
            }
        });
    }

    private Activity resolveActivity(Object fragment) {
        if (fragment != null) {
            try {
                Object act = callMethod(fragment, "getActivity");
                if (act instanceof Activity activity) {
                    return activity;
                }
            } catch (Throwable ignored) {
            }
        }
        return mCurrentActivityRef.get();
    }

    private PackageInfo resolvePackageInfo(Object fragment) {
        if (fragment != null) {
            try {
                Field piField = findFirstFieldByExactTypeOrNull(fragment.getClass(), PackageInfo.class);
                if (piField != null) {
                    piField.setAccessible(true);
                    PackageInfo info = (PackageInfo) piField.get(fragment);
                    if (info != null) {
                        return info;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return mLastPackageInfo;
    }

    /**
     * 处理偏好设置点击事件
     */
    private void handlePreferenceClick(String key, String title, Activity act, Resources modRes, PackageInfo pkgInfo, HookParam param) {
        switch (key) {
            case "apk_filename" -> handleCopyPath(act, title, pkgInfo.applicationInfo.sourceDir, param);
            case "data_path" -> handleCopyPath(act, title, pkgInfo.applicationInfo.dataDir, param);
            case "open_in_market" -> handleOpenInMarket(act, pkgInfo, param);
            case "open_in_app" -> handleOpenInApp(act, modRes, pkgInfo, param);
        }
    }

    /**
     * 处理复制路径
     */
    private void handleCopyPath(Activity act, String title, String path, HookParam param) {
        ClipboardManager clipboard = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(title, path));
        }

        int toastResId = act.getResources().getIdentifier(
            "app_manager_copy_pkg_to_clip", "string", act.getPackageName());
        if (toastResId != 0) {
            Toast.makeText(act, toastResId, Toast.LENGTH_SHORT).show();
        }

        param.setResult(true);
    }

    /**
     * 处理在应用市场打开
     */
    private void handleOpenInMarket(Activity act, PackageInfo pkgInfo, HookParam param) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW,
                Uri.parse("market://details?id=" + pkgInfo.packageName));
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            act.startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            // 降级到 Google Play 网页版
            Intent intent = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=" + pkgInfo.packageName));
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            act.startActivity(intent);
        }
        param.setResult(true);
    }

    /**
     * 处理启动应用
     */
    private void handleOpenInApp(Activity act, Resources modRes, PackageInfo pkgInfo, HookParam param) {
        Intent launchIntent = act.getPackageManager().getLaunchIntentForPackage(pkgInfo.packageName);

        if (launchIntent == null) {
            Toast.makeText(act, modRes.getString(R.string.app_details_nolaunch),
                Toast.LENGTH_SHORT).show();
            return;
        }

        int user = getUserIdFromIntent(act);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

        if (user != 0) {
            startActivityAsUser(act, launchIntent, user);
        } else {
            act.startActivity(launchIntent);
        }

        param.setResult(true);
    }

    /**
     * 从 Intent 获取用户 ID
     */
    private int getUserIdFromIntent(Activity act) {
        try {
            int uid = act.getIntent().getIntExtra("am_app_uid", -1);
            return (int) com.sevtinge.hyperceiler.libhook.base.BaseHook.callStaticMethod(UserHandle.class, "getUserId", uid);
        } catch (Throwable t) {
            XposedLog.w(TAG, getPackageName(), "getUserIdFromIntent error", t);
            return 0;
        }
    }

    /**
     * 以指定用户身份启动 Activity
     */
    private void startActivityAsUser(Activity act, Intent intent, int user) {
        try {
            com.sevtinge.hyperceiler.libhook.base.BaseHook.callMethod(act, "startActivityAsUser", intent,
                com.sevtinge.hyperceiler.libhook.base.BaseHook.newInstance(UserHandle.class, user));
        } catch (Throwable t) {
            XposedLog.w(TAG, getPackageName(), "startActivityAsUser error", t);
        }
    }
}

