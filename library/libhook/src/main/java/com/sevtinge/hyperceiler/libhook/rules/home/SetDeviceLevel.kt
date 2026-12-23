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
package com.sevtinge.hyperceiler.libhook.rules.home

import com.sevtinge.hyperceiler.libhook.appbase.mihome.HomeBaseHookNew
import com.sevtinge.hyperceiler.libhook.appbase.mihome.Version
import com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.Miui.isPad
import com.sevtinge.hyperceiler.libhook.utils.hookapi.LazyClass.SystemProperties
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createBeforeHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks

object SetDeviceLevel : HomeBaseHookNew() {
    private val mDeviceLevelUtilsClass by lazy {
        findClassIfExists("com.miui.home.launcher.common.DeviceLevelUtils")
    }
    private val mDeviceLevelUtilsNewClass by lazy {
        findClassIfExists("com.miui.home.common.utils.DeviceLevelUtils")
    }
    private val mDeviceConfigClass by lazy {
        findClassIfExists("com.miui.home.launcher.DeviceConfig")
    }
    private val mDeviceConfigNewClass by lazy {
        findClassIfExists("com.miui.home.common.device.DeviceConfigs")
    }

    private fun hookSystemProperties() {
        SystemProperties.findAllMethods {
            filter {
                name == "getBoolean" &&
                    parameterTypes.size >= 2 &&
                    parameterTypes[0] == String::class.java &&
                    parameterTypes[1] == Boolean::class.java
            }
        }.createHooks {
            before {
                if (it.args[0] == "ro.config.low_ram.threshold_gb") it.result = false
                if (it.args[0] == "ro.miui.backdrop_sampling_enabled") it.result = true
            }
        }
    }

    private fun hookCommonExtras(miuiHomeLogClassName: String) {
        findClassIfExists("com.miui.home.launcher.util.noword.NoWordSettingHelperKt")
            ?.findMethodOrNull { name("isNoWordAvailable") }
            ?.createBeforeHook { it.result = true }

        hookSystemProperties()

        findClassIfExists("com.miui.home.launcher.common.Utilities")
            ?.findMethodOrNull { name("canLockTaskView") }
            ?.createBeforeHook { it.result = true }

        findClassIfExists(miuiHomeLogClassName)
            ?.findMethodOrNull {
                name("log")
                parameterTypes(String::class.java, String::class.java)
            }?.createHook {
                replace { null }
            }

        findClassIfExists("com.xiaomi.onetrack.OneTrack")
            ?.findMethodOrNull { name("isDisable") }
            ?.createBeforeHook { it.result = true }
    }

    @Version(isPad = false, min = 600000000)
    private fun initOS3Hook() {
        findClassIfExists("miuix.device.DeviceUtils")
            ?.findMethodOrNull { name("getQualcommCpuLevel") }
            ?.createHook { returnConstant(2) }

        mDeviceConfigClass?.findMethodOrNull { name("isSupportCompleteAnimation") }
            ?.createHook { returnConstant(true) }

        mDeviceConfigNewClass?.apply {
            findMethodOrNull { name("isLowLevelDevice") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isMiuiLiteVersion") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isMiuiLiteOrMiddleVersion") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isSupportSuperXiaoai") }?.createHook { returnConstant(true) }
        }

        mDeviceLevelUtilsNewClass?.apply {
            findMethodOrNull { name("isUseSimpleAnim") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("getDeviceLevel") }?.createHook { returnConstant(2) }
            findMethodOrNull { name("isLowLevelOrLiteDevice") }?.createHook { returnConstant(false) }
        }

        hookCommonExtras("com.miui.home.common.MiuiHomeLog")
    }

    @Version(isPad = true, min = 450000000)
    private fun initPadHook() {
        findClassIfExists("com.miui.home.launcher.common.CpuLevelUtils")
            ?.findMethodOrNull { name("getQualcommCpuLevel"); paramCount(1) }
            ?.createHook { returnConstant(2) }

        findClassIfExists("miuix.device.DeviceUtils")
            ?.findMethodOrNull { name("getQualcommCpuLevel") }
            ?.createHook { returnConstant(2) }

        mDeviceConfigClass?.apply {
            findMethodOrNull { name("isMiuiLiteVersion") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isSupportCompleteAnimation") }?.createHook { returnConstant(true) }
            findMethodOrNull { name("isMiuiLiteOrMiddleVersion") }?.createHook { returnConstant(false) }
        }

        mDeviceLevelUtilsClass?.apply {
            findMethodOrNull { name("isLowLevelDevice") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isLowLevelDeviceFromFolme") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isUseSimpleAnim") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("getDeviceLevel") }?.createHook { returnConstant(2) }
            findMethodOrNull { name("isLowLevelOrLiteDevice") }?.createHook { returnConstant(false) }
        }

        hookCommonExtras("com.miui.home.launcher.MiuiHomeLog")
    }

    override fun initBase() {
        if (isPad()) {
            initPadHook()
            return
        }

        val qualcommCpuLevelMethod =
            findClassIfExists("com.miui.home.launcher.common.CpuLevelUtils")
                ?.findMethodOrNull { name("getQualcommCpuLevel"); paramCount(1) }
                ?: findClassIfExists("miuix.animation.utils.DeviceUtils")
                    ?.findMethodOrNull { name("getQualcommCpuLevel"); paramCount(1) }
                ?: findClassIfExists("miuix.device.DeviceUtils")
                    ?.findMethodOrNull { name("getQualcommCpuLevel"); paramCount(1) }
        qualcommCpuLevelMethod?.createHook { returnConstant(2) }

        mDeviceConfigClass?.apply {
            findMethodOrNull { name("isSupportCompleteAnimation") }?.createHook { returnConstant(true) }
            findMethodOrNull { name("isMiuiLiteVersion") }?.createHook { returnConstant(false) }
            findMethodOrNull { name("isMiuiLiteOrMiddleVersion") }?.createHook { returnConstant(false) }
        }

        mDeviceLevelUtilsClass?.apply {
            findMethodOrNull { name("isUseSimpleAnim") }?.createHook { returnConstant(false) }
                ?: mDeviceConfigClass?.findMethodOrNull { name("isUseSimpleAnim") }
                    ?.createHook { returnConstant(false) }
            findMethodOrNull { name("getDeviceLevel") }?.createHook { returnConstant(2) }
            findMethodOrNull { name("isLowLevelOrLiteDevice") }?.createHook { returnConstant(false) }
        }

        findClassIfExists("com.miui.home.launcher.MIUIWidgetUtil")
            ?.findMethodOrNull { name("isMIUIWidgetSupport") }
            ?.createBeforeHook { it.result = true }

        hookCommonExtras("com.miui.home.launcher.MiuiHomeLog")
    }
}
