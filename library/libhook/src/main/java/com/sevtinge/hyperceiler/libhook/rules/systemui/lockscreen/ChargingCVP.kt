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
package com.sevtinge.hyperceiler.libhook.rules.systemui.lockscreen

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.PowerManager
import android.util.ArrayMap
import android.widget.TextView
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.callStaticMethod
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getStaticObjectFieldOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.setObjectField
import java.io.BufferedReader
import java.io.FileReader
import java.lang.reflect.Method
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

object ChargingCVP : BaseHook() {
    private const val STATE_TEXT_VIEW = "ChargingCVP.textView"
    private val updateFailureLogged = AtomicBoolean(false)
    private val showSpacingValue by lazy {
        PrefsBridge.getBoolean("system_ui_lock_screen_show_spacing_value")
    }
    private val isShowTemp by lazy {
        PrefsBridge.getBoolean("system_ui_show_battery_temperature")
    }
    private val isShowMoreC by lazy {
        PrefsBridge.getBoolean("system_ui_show_charging_c_more")
    }

    @SuppressLint("SetTextI18n")
    override fun init() {
        // 去除单行限制
        val clazzDependency = findClass("com.android.systemui.Dependency")
        val clazzKeyguardIndicationController =
            findClass("com.android.systemui.statusbar.KeyguardIndicationController")

        if (showSpacingValue) {
            BaseHook.getHotReloadRuntimeState(STATE_TEXT_VIEW, TextView::class.java)
                ?.let { textView ->
                    runCatching {
                        setShowSpacing(clazzDependency, clazzKeyguardIndicationController, textView)
                    }.onFailure {
                        XposedLog.e(TAG, lpparam.packageName, "ChargingCVP setShowSpacing failed", it)
                    }
                }
        }

        findClassIfExists("com.android.systemui.statusbar.phone.KeyguardIndicationTextView")?.constructors?.toList()?.createHooks {
            after { param ->
                (param.thisObject as TextView).apply {
                    isSingleLine = false
                    textSize = 8.2f
                }
                if (showSpacingValue) {
                    // 是否更改刷新频率
                    runCatching {
                        setShowSpacing(
                            clazzDependency,
                            clazzKeyguardIndicationController,
                            param.thisObject as TextView
                        )
                    }.onFailure {
                        XposedLog.e(TAG, lpparam.packageName, "ChargingCVP setShowSpacing failed", it)
                    }
                }
            }
        }


        // 修改底部文本信息
        (findClassIfExists("com.miui.charge.ChargeUtils")
            ?: findClass("com.android.keyguard.charge.ChargeUtils"))
            .findMethod { name("getChargingHintText"); paramCount(3) }
            .createHook {
                after { param ->
                    param.result = param.result?.let {
                        "${getTemp()}$it\n${getCVP()}"
                    }
                }
            }

    }

    private fun findUpdateIndicationMethod(clazz: Class<*>): Pair<Method, Int>? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            current.declaredMethods.firstOrNull { m ->
                m.name == "updateDeviceEntryIndication" &&
                    m.parameterTypes.size == 1 &&
                    m.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }?.let { method ->
                method.isAccessible = true
                return method to 1
            }
            current = current.superclass
        }
        current = clazz
        while (current != null && current != Any::class.java) {
            current.declaredMethods.firstOrNull { m ->
                m.name == "updateDeviceEntryIndication" &&
                    m.parameterTypes.size == 2 &&
                    m.parameterTypes[1] == Boolean::class.javaPrimitiveType
            }?.let { method ->
                method.isAccessible = true
                return method to 2
            }
            current = current.superclass
        }
        return null
    }

    private fun setShowSpacing(
        clazzDependency: Class<*>,
        clazzKeyguardIndicationController: Class<*>,
        textView: TextView
    ) {
        val keyguardIndicationController = runCatching {
            clazzDependency.callStaticMethod("get", clazzKeyguardIndicationController)
        }.getOrNull() ?: runCatching {
            val clazzMiuiStub = findClassIfExists("miui.stub.MiuiStub") ?: return@runCatching null
            val instanceMiuiStub = clazzMiuiStub.getStaticObjectFieldOrNull("INSTANCE") ?: return@runCatching null
            val mSysUIProvider = instanceMiuiStub.getObjectFieldOrNull("mSysUIProvider") ?: return@runCatching null
            val mKeyguardIndicationController =
                mSysUIProvider.getObjectFieldOrNull("mKeyguardIndicationController") ?: return@runCatching null
            mKeyguardIndicationController.callMethod("get")
        }.getOrNull() ?: run {
            XposedLog.w(TAG, lpparam.packageName, "ChargingCVP: KeyguardIndicationController unavailable, skip refresh")
            return
        }

        val screenOnOffReceiver = object : BroadcastReceiver() {
            @Volatile
            var detached = false
            val handler = Handler(textView.context.mainLooper)
            val runnable = object : Runnable {
                private val clazzMiuiDependency by lazy {
                    findClassIfExists("com.miui.systemui.MiuiDependency")
                }
                private val clazzMiuiChargeController by lazy {
                    findClassIfExists("com.miui.charge.MiuiChargeController")
                }
                private val clazzChargeUtils by lazy {
                    findClassIfExists("com.miui.charge.ChargeUtils")
                        ?: findClassIfExists("com.android.keyguard.charge.ChargeUtils")
                }
                private var cachedChargeController: Any? = null
                private var cachedUpdateMethod: Pair<Method, Int>? = null
                private var updateMethodLookupDone = false

                private fun resolveChargeController(): Any? {
                    cachedChargeController?.let { return it }
                    val depClass = clazzMiuiDependency ?: return null
                    val ctrlClass = clazzMiuiChargeController ?: return null
                    val controller = runCatching {
                        depClass.callStaticMethod("get", ctrlClass)
                    }.getOrNull() ?: runCatching {
                        val sDependency = depClass.getStaticObjectFieldOrNull("sDependency") ?: return@runCatching null
                        val mProviders = sDependency.getObjectFieldOrNull("mProviders") as? ArrayMap<*, *>
                            ?: return@runCatching null
                        mProviders[ctrlClass]?.getObjectFieldOrNull("f$0")?.callMethod("get")
                    }.getOrNull()
                    if (controller != null) {
                        cachedChargeController = controller
                    }
                    return controller
                }

                override fun run() {
                    if (detached) return
                    runCatching {
                        doUpdateForHyperOS()
                    }.onFailure {
                        if (updateFailureLogged.compareAndSet(false, true)) {
                            XposedLog.e(TAG, lpparam.packageName, "ChargingCVP update failed", it)
                        }
                    }
                    if (detached) return
                    val spacing = PrefsBridge.getInt("system_ui_lock_screen_show_spacing", 6).coerceAtLeast(1)
                    handler.postDelayed(
                        this,
                        spacing * 500L
                    )
                }

                fun doUpdateForHyperOS() {
                    val chargeController = resolveChargeController() ?: return
                    val mBatteryStatus = chargeController.getObjectFieldOrNull("mBatteryStatus") ?: return
                    val level = mBatteryStatus.getObjectFieldOrNull("level") as? Int ?: return
                    val plugged = mBatteryStatus.getObjectFieldOrNull("plugged") as? Int ?: return
                    val isPluggedIn = runCatching {
                        mBatteryStatus.javaClass.callStaticMethod("isPluggedIn", plugged) as? Boolean
                    }.getOrNull() ?: (plugged == 1 || plugged == 2 || plugged == 4)
                    if (!isPluggedIn) return
                    val mContext = chargeController.getObjectFieldOrNull("mContext") ?: textView.context
                    val chargeUtils = clazzChargeUtils ?: return
                    val chargingHintText = callStaticMethod(
                        chargeUtils,
                        "getChargingHintText",
                        level,
                        isPluggedIn,
                        mContext
                    ) ?: return
                    keyguardIndicationController.setObjectField("mComputePowerIndication", chargingHintText)
                    if (!updateMethodLookupDone) {
                        cachedUpdateMethod = findUpdateIndicationMethod(keyguardIndicationController.javaClass)
                        updateMethodLookupDone = true
                    }
                    val (updateMethod, argCount) = cachedUpdateMethod ?: run {
                        if (updateFailureLogged.compareAndSet(false, true)) {
                            XposedLog.w(
                                TAG,
                                lpparam.packageName,
                                "ChargingCVP: updateDeviceEntryIndication method not found on ${keyguardIndicationController.javaClass.name}"
                            )
                        }
                        return
                    }
                    if (argCount == 1) {
                        updateMethod.invoke(keyguardIndicationController, false)
                    } else {
                        val firstArg = if (updateMethod.parameterTypes[0] == Boolean::class.javaPrimitiveType) {
                            false
                        } else {
                            null
                        }
                        updateMethod.invoke(keyguardIndicationController, firstArg, false)
                    }
                }
            }

            init {
                if ((textView.context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive == true) {
                    handler.post(runnable)
                }
            }

            override fun onReceive(context: Context, intent: Intent) {
                if (detached) return
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        handler.removeCallbacks(runnable)
                        handler.post(runnable)
                    }

                    Intent.ACTION_SCREEN_OFF -> {
                        handler.removeCallbacks(runnable)
                    }
                }
            }
        }

        val appContext = textView.context.applicationContext ?: textView.context
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        appContext.registerReceiver(
            screenOnOffReceiver, filter, Context.RECEIVER_EXPORTED
        )
        val detachListener = object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {}
            override fun onViewDetachedFromWindow(v: android.view.View) {
                v.removeOnAttachStateChangeListener(this)
                screenOnOffReceiver.detached = true
                screenOnOffReceiver.handler.removeCallbacks(screenOnOffReceiver.runnable)
                runCatching { appContext.unregisterReceiver(screenOnOffReceiver) }
            }
        }
        textView.addOnAttachStateChangeListener(detachListener)
        BaseHook.registerReceiverHotReloadCleanup(appContext, screenOnOffReceiver)
        BaseHook.registerHotReloadCleanup {
            textView.removeOnAttachStateChangeListener(detachListener)
            screenOnOffReceiver.detached = true
            screenOnOffReceiver.handler.removeCallbacks(screenOnOffReceiver.runnable)
        }
        BaseHook.putHotReloadRuntimeState(STATE_TEXT_VIEW, textView)
    }

    private fun getTemp(): String {
        var temp = 0.0

        try {
            BufferedReader(FileReader("/sys/class/power_supply/battery/temp")).use { reader ->
                temp = BigDecimal(reader.readLine().toDouble() / 10.0)
                    .setScale(1, RoundingMode.HALF_UP)
                    .toDouble()
            }
        } catch (_: Exception) {
            temp = 0.0
        }

        return if (isShowTemp) "$temp ℃ · " else ""
    }

    @SuppressLint("DefaultLocale")
    private fun getCVP(): String {
        runCatching {
            var current = 0.0
            var voltage = 0.0
            val watt: Double by lazy {
                current * voltage
            }

            current = FileReader("/sys/class/power_supply/battery/current_now").use { fileReader ->
                BufferedReader(fileReader).use { bufferedReader ->
                    -1.0 * bufferedReader.readLine().toDouble() / 1000000.0
                }
            }
            voltage = FileReader("/sys/class/power_supply/battery/voltage_now").use { fileReader ->
                BufferedReader(fileReader).use { bufferedReader ->
                    bufferedReader.readLine().toDouble() / 1000000.0
                }
            }

            // 计算功率信息
            val power = String.format("%.2f", watt)

            // 电流展示逻辑设置
            val mCurrent = if (isShowMoreC) {
                "${(current * 1000).toInt()} mA"
            } else {
                "${String.format("%.1f", abs(current))} A"
            }
            val mVoltage = "${String.format("%.1f", voltage)} V"

            // 判断充满信息是否归零
            val showBattery = if (current == 0.0) {
                ""
            } else {
                "$mCurrent · $mVoltage · $power W"
            }

            // 输出展示信息
            return showBattery
        }
        return ""
    }
}
