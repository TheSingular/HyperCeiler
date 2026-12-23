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
package com.sevtinge.hyperceiler.libhook.rules.systemui.statusbar.mobile

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.SparseArray
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.createBitmap
import androidx.core.util.size
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.common.utils.api.ProjectApi
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.api.DisplayUtils
import com.sevtinge.hyperceiler.libhook.utils.hookapi.StateFlowHelper.setStateFlowValue
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.Dependency
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.MobileClass.miuiMobileIconBinder
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.MobileClass.mobileSignalController
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.MobileClass.modernStatusBarMobileView
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.MobileClass.networkController
import com.sevtinge.hyperceiler.libhook.utils.hookapi.systemui.MobilePrefs.showMobileType
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool.getModuleRes
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.findViewByIdName
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.getIdByName
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.callMethodAs
import io.github.lingqiqi5211.ezhooktool.core.callStaticMethod
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.core.loadClassOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.EzXposed
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getAdditionalInstanceField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getBooleanField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getIntField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldAs
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.setAdditionalInstanceField
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer


class DualRowSignalHookV : BaseHook() {
    private val rightMargin by lazy {
        PrefsBridge.getInt("system_ui_statusbar_mobile_network_icon_right_margin", 8) - 8
    }
    private val leftMargin by lazy {
        PrefsBridge.getInt("system_ui_statusbar_mobile_network_icon_left_margin", 8) - 8
    }
    private val iconScale by lazy {
        PrefsBridge.getInt("system_ui_statusbar_mobile_network_icon_size", 100)
    }
    private val verticalOffset by lazy {
        PrefsBridge.getInt("system_ui_statusbar_mobile_network_icon_vertical_offset", 40)
    }

    private val selectedIconStyle by lazy {
        PrefsBridge.getString("system_ui_status_mobile_network_icon_style", "")
    }
    private val selectedIconTheme by lazy {
        PrefsBridge.getStringAsInt("system_ui_statusbar_iconmanage_mobile_network_icon_theme", 1)
    }

    private val mobileInfo = MobileInfo
    private val dualSignalResMap = ConcurrentHashMap<String, Bitmap>(16)
    @Volatile
    private var cachedModuleRes: Resources? = null
    @Volatile
    private var networkControllerInstance: Any? = null
    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val methodCache = ConcurrentHashMap<String, Method>()

    private val setImageResWithTintLight by lazy {
        requiredMember("SetImageResWithTintLight") { bridge ->
            bridge.findMethod {
                matcher {
                    declaredClass(miuiMobileIconBinder)
                    // modifiers = Modifier.STATIC
                    name("setImageResWithTintLight", StringMatchType.Contains)
                }
            }.singleOrNull()
        } as Method
    }

    override fun useDexKit(): Boolean = true

    override fun initDexKit(): Boolean {
        setImageResWithTintLight
        return true
    }

    override fun init() {
        val mobileTypeLayoutHooked = hookMobileTypeLayoutParams()
        if (!showMobileType && !mobileTypeLayoutHooked) {
            setDensityReplacement(
                "com.android.systemui",
                "dimen",
                "status_bar_mobile_type_half_to_top_distance",
                3f
            )
            setDensityReplacement(
                "com.android.systemui",
                "dimen",
                "status_bar_mobile_left_inout_over_strength",
                0f
            )
            setDensityReplacement(
                "com.android.systemui",
                "dimen",
                "status_bar_mobile_type_middle_to_strength_start",
                -0.4f
            )
        }

        // 监听信号
        listenMobileSignal()
        // 设置图标
        setDualSignalIcon()
        // 调整移动网络位置及缩放
        setDualRowStyle()
    }

    private fun hookMobileTypeLayoutParams(): Boolean {
        val method = miuiMobileIconBinder.declaredMethods.firstOrNull {
            it.name == "updateMobileTypeLayoutParams" && it.parameterCount == 3
        } ?: return false
        return runCatching {
            findAndHookMethod(
                miuiMobileIconBinder,
                "updateMobileTypeLayoutParams",
                method.parameterTypes[0],
                method.parameterTypes[1],
                method.parameterTypes[2],
                object : IMethodHook {
                    override fun after(param: HookParam) {
                        if (getActiveMobileControllerCount() <= 1) return
                        val drawable = param.args[0] ?: return
                        val imageView = param.args[2] as? ImageView ?: return
                        val lp = imageView.layoutParams as? ViewGroup.MarginLayoutParams ?: return
                        val mHeight = getCachedIntField(drawable, "mHeight", -1)
                        if (mHeight < 0) return
                        val targetTopMargin = DisplayUtils.dp2px(3f) - (mHeight / 2)
                        if (lp.topMargin != targetTopMargin) {
                            lp.topMargin = targetTopMargin
                            imageView.layoutParams = lp
                        }
                    }
                }
            ) != null
        }.getOrDefault(false)
    }

    private fun findFieldCached(clazz: Class<*>, name: String): Field? {
        val key = "${clazz.name}#$name"
        fieldCache[key]?.let { return it }
        var cur: Class<*>? = clazz
        while (cur != null && cur != Any::class.java) {
            try {
                val f = cur.getDeclaredField(name).apply { isAccessible = true }
                fieldCache.putIfAbsent(key, f)
                return f
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        return null
    }

    private fun findNoArgMethodCached(clazz: Class<*>, name: String): Method? {
        val key = "${clazz.name}#$name()"
        methodCache[key]?.let { return it }
        var cur: Class<*>? = clazz
        while (cur != null && cur != Any::class.java) {
            try {
                val m = cur.getDeclaredMethod(name).apply { isAccessible = true }
                methodCache.putIfAbsent(key, m)
                return m
            } catch (_: NoSuchMethodException) {
                cur = cur.superclass
            }
        }
        return null
    }

    private fun getCachedObjectField(target: Any, fieldName: String): Any? {
        val f = findFieldCached(target.javaClass, fieldName) ?: return null
        return try { f.get(target) } catch (_: Throwable) { null }
    }

    private fun getCachedBooleanField(target: Any, fieldName: String, defaultValue: Boolean): Boolean {
        val f = findFieldCached(target.javaClass, fieldName) ?: return defaultValue
        return try { f.getBoolean(target) } catch (_: Throwable) { defaultValue }
    }

    private fun getCachedIntField(target: Any, fieldName: String, defaultValue: Int): Int {
        val f = findFieldCached(target.javaClass, fieldName) ?: return defaultValue
        return try { f.getInt(target) } catch (_: Throwable) { defaultValue }
    }

    private fun callCachedIntMethod(target: Any, methodName: String, defaultValue: Int): Int {
        val m = findNoArgMethodCached(target.javaClass, methodName) ?: return defaultValue
        return try { (m.invoke(target) as? Int) ?: defaultValue } catch (_: Throwable) { defaultValue }
    }

    private fun getActiveMobileControllerCount(): Int {
        val controller = networkControllerInstance ?: return 0
        return try {
            (getCachedObjectField(controller, "mMobileSignalControllers") as? SparseArray<*>)?.size ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 1
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 1
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }

    private fun getOrLoadDualSignalBitmap(context: Context, resName: String): Bitmap? {
        dualSignalResMap[resName]?.let { return it }
        val modRes = cachedModuleRes ?: getModuleRes(context.applicationContext ?: context).also {
            cachedModuleRes = it
        }
        val resId = modRes.getIdByName(resName, "drawable", ProjectApi.mAppModulePkg)
        if (resId == 0) return null
        val drawable = modRes.getDrawable(resId, null) ?: return null
        val bmp = drawableToBitmap(drawable)
        dualSignalResMap.putIfAbsent(resName, bmp)
        return dualSignalResMap[resName] ?: bmp
    }

   private fun setDualRowStyle() {
        modernStatusBarMobileView.findAllMethods { name("constructAndBind") }
            .single()
            .createHook {
                after { param ->
                    val rootView = param.result as ViewGroup
                    val subId = rootView.getIntField("subId")
                    val mobileGroup = rootView.findViewByIdName("mobile_group") as LinearLayout
                    mobileGroup.setPadding(
                        DisplayUtils.dp2px(leftMargin * 0.5f), 0,
                        DisplayUtils.dp2px(rightMargin * 0.5f), 0
                    )

                    val mobileSignal = mobileGroup.findViewByIdName("mobile_signal") as ImageView
                    val mobileSignal2 = ImageView(mobileSignal.context).apply {
                        adjustViewBounds = true
                        tag = "mobile_signal2"
                    }

                    val signalGroup = mobileSignal.parent as FrameLayout
                    signalGroup.addView(
                        mobileSignal2,
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )

                    fun adjustTopMargin(view: View?) {
                        (view?.layoutParams as? FrameLayout.LayoutParams)?.let {
                            it.topMargin = -18
                            view.layoutParams = it
                        }
                    }
                    adjustTopMargin(mobileGroup.findViewByIdName("mobile_small_hd") as? ImageView)
                    adjustTopMargin(mobileGroup.findViewByIdName("mobile_small_roam") as? ImageView)
                    adjustTopMargin(mobileGroup.findViewByIdName("mobile_satellite") as? ImageView)

                    if (verticalOffset != 40) {
                        signalGroup.translationY = DisplayUtils.dp2px(
                            (verticalOffset - 40) * 0.1f
                        ).toFloat()
                    }

                    val lp = mobileSignal.layoutParams as FrameLayout.LayoutParams
                    lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                    if (iconScale != 100) {
                        lp.height = DisplayUtils.dp2px(iconScale / 10 * 2.0f)
                        lp.gravity = Gravity.CENTER
                    } else {
                        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    mobileSignal.layoutParams = lp
                    mobileSignal2.layoutParams = lp

                    mobileSignal.setAdditionalInstanceField("subId", subId)
                }
            }
    }

    private fun listenMobileSignal() {
        var hasStopUseOneSim = false
        var reuseCache: Map<*, *>? = null

        val miuiIconManagerFactory =
            loadClassOrNull("com.android.systemui.statusbar.phone.MiuiIconManagerFactory")
        mobileSignalController.findAllMethods { name("notifyListeners") }
            .single()
            .createHook {
                after { param ->
                    val signalController = param.thisObject
                    if (networkControllerInstance == null) {
                        networkControllerInstance = getCachedObjectField(signalController, "mNetworkController")
                    }

                    val currentState = getCachedObjectField(signalController, "mCurrentState") ?: return@after
                    val dataSim = getCachedBooleanField(currentState, "dataSim", false)
                    val signalStrength = getCachedObjectField(currentState, "signalStrength")
                    val level = signalStrength?.let {
                        val v = callCachedIntMethod(it, "getMiuiLevel", Int.MIN_VALUE)
                        if (v != Int.MIN_VALUE) v else null
                    }
                    var isChanged: Boolean

                    if (dataSim) {
                        val subscriptionInfo = getCachedObjectField(signalController, "mSubscriptionInfo")
                            ?: return@after
                        val subscriptionId = callCachedIntMethod(subscriptionInfo, "getSubscriptionId", -1)
                        if (subscriptionId == -1) return@after

                        val isSubIdChanged = subscriptionId != mobileInfo.subId

                        isChanged = isSubIdChanged || level != mobileInfo.dataSimLevel
                        mobileInfo.subId = subscriptionId
                        mobileInfo.dataSimLevel = level ?: 0
                    } else {
                        isChanged = level != mobileInfo.noDataSimLevel
                        mobileInfo.noDataSimLevel = level ?: 0
                    }

                    if (hasStopUseOneSim) {
                        isChanged = true
                        mobileInfo.noDataSimLevel = 0
                    }

                    if (!isChanged || mobileInfo.subId == -1) {
                        return@after
                    }

                    if (reuseCache == null) {
                        if (miuiIconManagerFactory != null &&
                            Dependency.dependencies.contains(miuiIconManagerFactory) == true
                        ) {
                            reuseCache = Dependency.miuiLegacyDependency
                                ?.getObjectField("mMiuiIconManagerFactory")
                                ?.callMethod("get")
                                ?.getObjectField("mMobileUiAdapter")
                                ?.getObjectField("mobileIconsViewModel")
                                ?.getObjectField("reuseCache") as Map<*, *>?
                        } else {
                            return@after
                        }
                    }

                    reuseCache?.get(mobileInfo.subId)?.let {
                        setStateFlowValue(
                            it.callMethod("getThird")?.getObjectField("signalIconId"),
                            -1
                        )
                    }
                }
            }

        networkController.findAllMethods { name("setCurrentSubscriptionsLocked") }
            .single()
            .createHook {
                before { param ->
                    val networkController = param.thisObject
                    val subList = param.args[0] as List<*>

                    val currentSubscriptions =
                        networkController.getObjectFieldAs<List<*>>("mCurrentSubscriptions")

                    hasStopUseOneSim = currentSubscriptions.size > subList.size
                }
            }
    }

    /**
     * 涉及到状态栏组件反色的方法
     *
     * 最初版本(版本未知):
     *   -> access$setImageResWithTintLight
     *   -> access$resetImageWithTintLight
     *   -> access$setTintColor
     *     14系列没有此方法导致移动网络类型单独显示不能正常反色
     *
     * K60U(OS2.0.0.31) / 2024-12-06:
     *   -> setImageResWithTintLight
     *   -> access$resetImageWithTintLight
     *   -> setTintColor
     *
     * 13系列 / 2024-12-06:
     *   -> access$setImageResWithTintLight
     *   access$resetImageWithTintLight 和 access$setTintColor 改成了 lambda 内联
     *
     * 14系列 / 2024-12-07:
     *   同上
     */
    private fun setDualSignalIcon() {
        setImageResWithTintLight.createHook {
            before { param ->
                val icon = param.args[0] as ImageView
                if (icon.id == EzXposed.appContext.getIdByName("mobile_signal")) {
                    val pair = param.args[2] ?: return@before

                    setIconImageWithTintLightColor(
                        icon, Triple(
                            pair.callMethodAs("getFirst"),
                            pair.callMethodAs("getSecond"),
                            null
                        )
                    )
                    param.result = null
                }
            }
        }

        val resetImageWithTintLight = miuiMobileIconBinder.findAllMethods {
            name($$"access$resetImageWithTintLight")
        }.singleOrNull()
        if (resetImageWithTintLight != null) {
            resetImageWithTintLight.createHook {
                before { param ->
                    val icon = param.args[0] as ImageView
                    if (icon.id == EzXposed.appContext.getIdByName("mobile_signal")) {
                        setIconImageWithTintLightColor(
                            icon, Triple(
                                param.args[1] as Boolean,
                                param.args[2] as Boolean,
                                null
                            )
                        )
                        param.result = null
                    }
                }
            }
        } else {
            val javaAdapterKt = loadClass("com.android.systemui.util.kotlin.JavaAdapterKt")
            miuiMobileIconBinder.findAllMethods { name("bind") }
                .single()
                .createHook {
                    after { param ->
                        val viewBinding = param.result ?: return@after

                        val tintLightColorFlow = try {
                            viewBinding.getObjectField($$"$tintLightColorFlow")
                        } catch (e: Exception) {
                            XposedLog.e(TAG, lpparam.packageName, e)
                            null
                        } ?: return@after
                        val container = param.args[0] as View
                        val mobileSignal = container.findViewByIdName("mobile_signal") as ImageView

                        javaAdapterKt.callStaticMethod(
                            "collectFlow",
                            container,
                            tintLightColorFlow,
                            Consumer<Any> {
                                setIconImageWithTintLightColor(
                                    mobileSignal, Triple(
                                        it.callMethodAs("getFirst"),
                                        it.callMethodAs("getSecond"),
                                        it.callMethodAs("getThird")
                                    )
                                )
                            }
                        )
                    }
                }
        }
    }

    private fun setIconImageWithTintLightColor(
        mobileSignal: ImageView,
        tintLightColor: Triple<Boolean, Boolean, Int?>
    ) {
        val subId = mobileSignal.getAdditionalInstanceField("subId")
        if (subId == null || subId != mobileInfo.subId) {
            return
        }

        val signalGroup = mobileSignal.parent as FrameLayout
        val mobileSignal2 = signalGroup.findViewWithTag<ImageView?>("mobile_signal2")
        val isUseTint = tintLightColor.first
        val isLight = tintLightColor.second
        val color = tintLightColor.third

        val (mobileSignalIcon, mobileSignal2Icon) = getDualSignalIconPairBitmap(
            mobileSignal.context, isUseTint, isLight
        )
        if (mobileSignalIcon != null && mobileSignal2Icon != null) {
            mobileSignal.post {
                mobileSignal.setImageBitmap(mobileSignalIcon)
                mobileSignal2?.setImageBitmap(mobileSignal2Icon)
                mobileSignal2?.imageTintList = if (color != null) {
                    // 清除 tag 跳过原始图标设置
                    mobileSignal.tag = null
                    if (isUseTint) {
                        ColorStateList.valueOf(color)
                    } else {
                        null
                    }
                } else {
                    mobileSignal.imageTintList
                }
            }
        }
    }

    private fun getSignalIconResName(
        slot: Int,
        level: Int,
        isUseTint: Boolean,
        isLight: Boolean
    ): String {
        val iconTheme = if (selectedIconTheme == 2) {
            "statusbar_signal_oa_"
        } else {
            "statusbar_signal_classic_"
        }

        val iconStyle = if (selectedIconTheme != 1 && selectedIconStyle.isNotEmpty()) {
            "_$selectedIconStyle"
        } else {
            ""
        }
        val colorMode = if ((!isUseTint || selectedIconStyle == "theme")) {
            if (!isLight) {
                "_dark"
            } else {
                ""
            }
        } else {
            "_tint"
        }

        return "$iconTheme${slot}_$level$colorMode$iconStyle"
    }

    private fun getDualSignalIconPairBitmap(
        context: Context,
        isUseTint: Boolean,
        isLight: Boolean
    ): Pair<Bitmap?, Bitmap?> {
        return Pair(
            getOrLoadDualSignalBitmap(context, getSignalIconResName(1, mobileInfo.dataSimLevel, isUseTint, isLight)),
            getOrLoadDualSignalBitmap(context, getSignalIconResName(2, mobileInfo.noDataSimLevel, isUseTint, isLight))
        )
    }

    data object MobileInfo {
        private const val ID_SUB_NO_DATA_SIM = -1

        var subId = ID_SUB_NO_DATA_SIM
        var dataSimLevel = 0
        var noDataSimLevel = 0

        fun reset() {
            subId = ID_SUB_NO_DATA_SIM
            dataSimLevel = 0
            noDataSimLevel = 0
        }

        override fun toString(): String {
            return "MobileInfo(subId=$subId, dataSimLevel=$dataSimLevel, noDataSimLevel=$noDataSimLevel)"
        }
    }
}
