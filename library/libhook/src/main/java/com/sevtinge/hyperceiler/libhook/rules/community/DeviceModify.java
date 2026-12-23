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

package com.sevtinge.hyperceiler.libhook.rules.community;

import android.os.Build;

import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.base.BaseHook;
import com.sevtinge.hyperceiler.libhook.utils.hookapi.dexkit.IDexKit;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.base.BaseData;

import java.lang.reflect.Method;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;


public class DeviceModify extends BaseHook {
    private Method mSystemPropertiesGetStringWithNullMethod;
    private Method mGetDeviceMethod;
    private Method mGetModelMethod;
    private Method mGetManufacturerMethod;

    @Override
    protected boolean useDexKit() {
        return true;
    }

    String mDevice;
    String mModel;
    String mManufacturer;

    @Override
    protected boolean initDexKit() {
        mSystemPropertiesGetStringWithNullMethod = requiredMember("SystemPropertiesGetStringWithNull", new IDexKit() {
            @Override
            public BaseData dexkit(DexKitBridge bridge) throws ReflectiveOperationException {
                MethodData methodData = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .declaredClass("com.xiaomi.vipbase.utils.SystemProperties")
                            .paramCount(1)
                            .returnType(String.class)
                        )).singleOrNull();
                return methodData;
            }
        });
        mGetDeviceMethod = requiredMember("GetDevice", new IDexKit() {
            @Override
            public BaseData dexkit(DexKitBridge bridge) throws ReflectiveOperationException {
                MethodData methodData = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .usingStrings("ro.product.mod_device")
                            .returnType(String.class)
                            .paramCount(0)
                        )).singleOrNull();
                return methodData;
            }
        });
        mGetModelMethod = requiredMember("GetModel", new IDexKit() {
            @Override
            public BaseData dexkit(DexKitBridge bridge) throws ReflectiveOperationException {
                MethodData methodData = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .usingStrings("ro.product.model")
                        )).singleOrNull();
                return methodData;
            }
        });
        mGetManufacturerMethod = requiredMember("GetManufacturer", new IDexKit() {
            @Override
            public BaseData dexkit(DexKitBridge bridge) throws ReflectiveOperationException {
                MethodData methodData = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                                .usingStrings("ro.product.manufacturer")
                        )).singleOrNull();
                return methodData;
            }
        });
        return true;
    }

    @Override
    public void init() {

        mDevice = PrefsBridge.getString("community_device_modify_device", "").trim();
        mModel = PrefsBridge.getString("community_device_modify_model", "").trim();
        mManufacturer = PrefsBridge.getString("community_device_modify_manufacturer", "").trim();

        if (!mDevice.isEmpty()) setStaticObjectField(Build.class, "DEVICE", mDevice);
        if (!mModel.isEmpty()) setStaticObjectField(Build.class, "MODEL", mModel);
        if (!mManufacturer.isEmpty()) setStaticObjectField(Build.class, "MANUFACTURER", mManufacturer);

        hookMethod(mSystemPropertiesGetStringWithNullMethod, new IMethodHook() {
            @Override
            public void before(HookParam param) {
                Object arg0 = param.getArgs()[0];
                if ("ro.product.model".equals(arg0) && !mModel.isEmpty()) {
                    param.setResult(mModel);
                } else if (("ro.product.mod_device".equals(arg0) || "ro.product.device".equals(arg0)) && !mDevice.isEmpty()) {
                    param.setResult(mDevice);
                } else if ("ro.product.manufacturer".equals(arg0) && !mManufacturer.isEmpty()) {
                    param.setResult(mManufacturer);
                }
            }
        });
        if (!mDevice.isEmpty()) {
            hookMethod(mGetDeviceMethod, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    param.setResult(mDevice);
                }
            });
        }
        if (!mModel.isEmpty()) {
            hookMethod(mGetModelMethod, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    param.setResult(mModel);
                }
            });
        }
        if (!mManufacturer.isEmpty()) {
            hookMethod(mGetManufacturerMethod, new IMethodHook() {
                @Override
                public void before(HookParam param) {
                    param.setResult(mManufacturer);
                }
            });
        }

    }
}
