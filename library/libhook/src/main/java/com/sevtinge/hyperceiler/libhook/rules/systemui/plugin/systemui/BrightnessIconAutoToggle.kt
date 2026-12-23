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
package com.sevtinge.hyperceiler.libhook.rules.systemui.plugin.systemui

import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import com.sevtinge.hyperceiler.common.log.XposedLog
import io.github.lingqiqi5211.ezhooktool.core.callMethod
import io.github.lingqiqi5211.ezhooktool.core.callMethodOrNull
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.core.java.Constructors
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createAfterHooks
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectFieldOrNullAs
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** 为控制中心亮度滑块图标添加点击切换自动亮度功能及自动亮度状态角标（兼容 OS2 16.0.5.87.0 与 OS3+）。 */
object BrightnessIconAutoToggle {
    private const val TAG = "BrightnessIconAutoToggle"
    private const val BADGE_SHIFT_DP = 6f
    private const val DEFAULT_HIGHLIGHT_COLOR = 0xffff9f05.toInt()
    private const val DEFAULT_NORMAL_COLOR = 0xff959595.toInt()
    private val bindings = WeakHashMap<View, IconBinding>()

    fun initLoaderHook(classLoader: ClassLoader) {
        val name = "miui.systemui.controlcenter.panel.main.brightness.BrightnessSliderController"
        runCatching {
            val clazz = loadClass(name, classLoader)
            Constructors.find(clazz).toList().createAfterHooks { param -> install(param.thisObject) }
            // OS2 BrightnessSliderController has 2 onBindViewHolder overloads (0-arg and 2-arg).
            clazz.findAllMethods { name("onBindViewHolder") }
                .toList()
                .createAfterHooks { param -> install(param.thisObject) }
            clazz.findMethod { name("updateIconProgress") }
                .createAfterHook { param -> install(param.thisObject) }
        }.onFailure {
            XposedLog.d(TAG, "class/method unavailable: $name")
        }
    }

    private fun install(controller: Any) {
        runCatching {
            val holder = controller.callMethod("getSliderHolder") ?: return
            val icon = resolveIconView(holder) ?: return
            val state = bindings[icon] ?: IconBinding(icon, controller).also { bindings[icon] = it }
            state.bindController(controller)
            val colorState = controller.getObjectFieldOrNullAs<Any>("currentColorState")
            if (colorState != null) {
                state.updateColor(colorState.toString() == "HIGHLIGHT")
            } else {
                val explicitColor = (holder.callMethodOrNull("getIconColorStateList") as? ColorStateList)?.defaultColor
                state.updateColor(highlighted = false, explicitColor = explicitColor)
            }
        }.onFailure {
            XposedLog.d(TAG, "install failed: ${it.message}")
        }
    }

    private fun resolveIconView(holder: Any): View? {
        holder.callMethodOrNull("getBinding")
            ?.getObjectFieldOrNullAs<View>("icon")
            ?.let { return it }
        (holder.callMethodOrNull("getIcon") as? View)?.let { return it }
        return holder.getObjectFieldOrNullAs<View>("itemView")?.let { v ->
            val id = v.resources.getIdentifier("icon", "id", "miui.systemui.plugin")
            if (id != 0) v.findViewById(id) else null
        }
    }

    private class IconBinding(icon: View, controller: Any) : View.OnAttachStateChangeListener,
        View.OnLayoutChangeListener {
        private val iconRef = WeakReference(icon)
        private var controllerRef = WeakReference(controller)
        private val resolver = icon.context.contentResolver
        private val badge = AutoBrightnessBadgeDrawable()
        private var badgeHostRef = WeakReference<ViewGroup>(null)
        private var observing = false
        private var lastAppliedColor: Int? = null
        private var cachedHighlightColor: Int? = null
        private var cachedNormalColor: Int? = null
        private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = syncMode()
        }

        init {
            icon.setOnClickListener { toggle() }
            icon.addOnAttachStateChangeListener(this)
            icon.addOnLayoutChangeListener(this)
            if (icon.isAttachedToWindow) onViewAttachedToWindow(icon)
        }

        fun bindController(controller: Any) {
            if (controllerRef.get() !== controller) controllerRef = WeakReference(controller)
        }

        fun updateColor(highlighted: Boolean, explicitColor: Int? = null) {
            val icon = iconRef.get() ?: return
            val color = when {
                explicitColor != null -> explicitColor
                highlighted -> cachedHighlightColor ?: resolveColor(
                    icon,
                    "toggle_slider_brightness_icon_color",
                    DEFAULT_HIGHLIGHT_COLOR
                ).also { cachedHighlightColor = it }
                else -> cachedNormalColor ?: resolveColor(
                    icon,
                    "toggle_slider_icon_color",
                    DEFAULT_NORMAL_COLOR
                ).also { cachedNormalColor = it }
            }
            if (lastAppliedColor == color) return
            lastAppliedColor = color
            badge.setColor(color)
        }

        private fun resolveColor(icon: View, name: String, fallback: Int): Int {
            val id = icon.resources.getIdentifier(name, "color", "miui.systemui.plugin")
            return if (id != 0) icon.context.getColor(id) else fallback
        }

        private fun syncMode() {
            val icon = iconRef.get() ?: return
            runCatching {
                val automatic = Settings.System.getInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                val shouldShow = automatic && icon.isAttachedToWindow
                val host = icon.parent as? ViewGroup
                if (shouldShow) {
                    if (badgeHostRef.get() !== host) {
                        badgeHostRef.get()?.overlay?.remove(badge)
                        badgeHostRef = WeakReference(host)
                        host?.overlay?.add(badge)
                    }
                } else {
                    removeBadge()
                }
                updateBounds(icon, host)
            }.onFailure {
                XposedLog.e(TAG, "sync mode failed: ${it.message}")
            }
        }

        private fun updateBounds(icon: View, host: ViewGroup? = badgeHostRef.get()) {
            if (host == null) return
            val size = (minOf(icon.width, icon.height) * 14f / 34f).toInt()
            val shift = (icon.resources.displayMetrics.density * BADGE_SHIFT_DP).toInt()
            val left = icon.left + icon.width - size + shift
            val top = icon.top
            badge.setBounds(left, top, left + size, top + size)
        }

        private fun removeBadge() {
            badgeHostRef.get()?.overlay?.remove(badge)
            badgeHostRef.clear()
        }

        private fun toggle() {
            runCatching {
                val controller = checkNotNull(controllerRef.get()) { "brightness controller unavailable" }
                val tile = resolveAutoBrightnessTile(controller)
                    ?: error("autobrightness QSTile unavailable")
                invokeTileClick(tile)
            }.onFailure {
                XposedLog.e(TAG, "toggle failed: ${it.message}")
            }
        }

        private fun resolveAutoBrightnessTile(controller: Any): Any? {
            // OS2 16.0.5.87.0 path
            controller.getObjectFieldOrNullAs<Any>("brightnessPanelTilesController")
                ?.callMethodOrNull("getQSTile", "autobrightness")
                ?.let { return it }
            // OS3+ path fallback
            val panelProvider = controller.getObjectFieldOrNullAs<Any>("brightnessPanelController") ?: return null
            val panel = panelProvider.callMethodOrNull("get") ?: return null
            val delegate = panel.callMethodOrNull("getDelegate") ?: return null
            val tiles = delegate.getObjectFieldOrNullAs<Any>("tilesDelegate") ?: return null
            return tiles.callMethod("getQSTile", "autobrightness")
        }

        private fun invokeTileClick(tile: Any) {
            // OS2 QSTile exposes 0-arg click(), whereas newer SystemUI uses click(Expandable).
            val zeroArgClick = tile.javaClass.methods.firstOrNull {
                it.name == "click" && it.parameterCount == 0
            }
            if (zeroArgClick != null) {
                zeroArgClick.invoke(tile)
            } else {
                tile.callMethod("click", null)
            }
        }

        override fun onViewAttachedToWindow(v: View) {
            if (!observing) {
                runCatching {
                    resolver.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
                        false, observer,
                    )
                    observing = true
                }.onFailure {
                    XposedLog.e(TAG, "register observer failed: ${it.message}")
                }
            }
            syncMode()
        }

        override fun onViewDetachedFromWindow(v: View) {
            if (observing) {
                resolver.unregisterContentObserver(observer)
                observing = false
            }
            removeBadge()
        }

        override fun onLayoutChange(
            v: View, left: Int, top: Int, right: Int, bottom: Int,
            oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
        ) = updateBounds(v)
    }

    private class AutoBrightnessBadgeDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DEFAULT_HIGHLIGHT_COLOR
            typeface = Typeface.DEFAULT_BOLD
        }
        private val shape = Path()

        override fun onBoundsChange(bounds: Rect) {
            shape.reset()
            val size = minOf(bounds.width(), bounds.height()).toFloat()
            if (size <= 0f) return
            paint.textSize = size * 0.82f
            paint.getTextPath("A", 0, 1, 0f, 0f, shape)
            val glyphBounds = RectF()
            shape.computeBounds(glyphBounds, true)
            shape.offset(
                bounds.exactCenterX() - glyphBounds.centerX(),
                bounds.exactCenterY() - glyphBounds.centerY()
            )
            invalidateSelf()
        }

        fun setColor(color: Int) {
            if (paint.color == color) return
            paint.color = color
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) = canvas.drawPath(shape, paint)

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
