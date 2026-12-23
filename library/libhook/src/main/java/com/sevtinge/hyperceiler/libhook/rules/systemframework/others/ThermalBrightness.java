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
package com.sevtinge.hyperceiler.libhook.rules.systemframework.others;

import static com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.System.isMoreAndroidVersion;
import static com.sevtinge.hyperceiler.libhook.base.BaseHook.findAndHookConstructor;
import static com.sevtinge.hyperceiler.libhook.base.BaseHook.setBooleanField;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;

import java.util.Arrays;

public class ThermalBrightness extends BaseHook {
    public final String displayPowerControllerImpl = "com.android.server.display.DisplayPowerControllerImpl";
    public final String automaticBrightnessControllerImpl = "com.android.server.display.AutomaticBrightnessControllerImpl";
    public final String thermalBrightnessController = "com.android.server.display.ThermalBrightnessController";
    public final String temperatureController = "com.android.server.display.TemperatureController";
    public final String thermalHelper = "com.android.server.audio.MultimediaMiPerception.utils.ThermalHelper";
    public final String thermalObserver = "com.android.server.display.ThermalObserver";


    @Override
    public void init() {
        try {
            findClass(displayPowerControllerImpl);
            findAndHookConstructor(displayPowerControllerImpl,
                new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        Object target = param.getThisObject();
                        setBooleanFieldIfExists(target, "SUPPORT_TEMEPERATURE_CONTROL", false);
                        setBooleanFieldIfExists(target, "mThermalBrightnessControlAvailable", false);
                        setBooleanFieldIfExists(target, "mApplyThermalBrightnessRate", false);
                    }
                }
            );
        } catch (Throwable e) {
            XposedLog.e(TAG, getPackageName(), "No found class: " + e);
        }

        try {
            findClass(automaticBrightnessControllerImpl);
            findAndHookConstructor(automaticBrightnessControllerImpl,
                new IMethodHook() {
                    @Override
                    public void after(HookParam param) {
                        setBooleanFieldIfExists(param.getThisObject(), "SUPPORT_TEMEPERATURE_CONTROL", false);
                    }
                }
            );
        } catch (Throwable e) {
            XposedLog.e(TAG, getPackageName(), "No found class: " + e);
        }

        // updateTemperature lives in a different class depending on the ROM
        hookReturnConstant(isMoreAndroidVersion(36) ? thermalHelper : temperatureController, "updateTemperature", null);
        hookReturnConstant(thermalObserver, "updateTemperature", null);

        hookAllMethods("com.android.server.display.DisplayPowerControllerImpl",
            "adjustBrightnessByThermal", new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    param.setResult(param.getArgs()[0]);
                }
            }
        );

        hookReturnConstant(displayPowerControllerImpl, "updateThermalBrightness", null, float.class);
        hookReturnConstant(thermalBrightnessController, "updateThermalBrightnessIfNeeded", false);
        hookReturnConstant(thermalBrightnessController, "updateConditionState", null, int.class);
    }

    private static void setBooleanFieldIfExists(Object target, String fieldName, boolean value) {
        if (target == null) return;
        if (findFieldIfExists(target.getClass(), fieldName) != null) {
            setBooleanField(target, fieldName, value);
        }
    }

    // These classes and methods differ between ROMs, so a missing target must only
    // skip its own hook instead of aborting the ones after it.
    private void hookReturnConstant(String className, String methodName, Object result, Class<?>... paramTypes) {
        Class<?> clazz = findClassIfExists(className);
        if (clazz == null) {
            XposedLog.w(TAG, getPackageName(), "Skip " + className + "." + methodName + ": class not found");
            return;
        }

        try {
            clazz.getDeclaredMethod(methodName, paramTypes);
        } catch (NoSuchMethodException e) {
            XposedLog.w(TAG, getPackageName(), "Skip " + className + "." + methodName + ": method not found");
            return;
        }

        try {
            Object[] args = Arrays.copyOf(paramTypes, paramTypes.length + 1, Object[].class);
            args[paramTypes.length] = returnConstant(result);
            findAndHookMethod(clazz, methodName, args);
        } catch (Throwable t) {
            XposedLog.e(TAG, getPackageName(), "Hook Failed in " + className + "." + methodName + ": ", t);
        }
    }
}
