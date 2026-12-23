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
package com.sevtinge.hyperceiler.libhook.rules.thememanager

import android.view.View
import android.widget.FrameLayout
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findAllMethods
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.core.java.Constructors
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import miui.drm.DrmManager
import java.lang.reflect.Method
import java.lang.reflect.Modifier

class DisableThemeAdNew : BaseHook() {
    private var globalAdManagerChecks: List<Method> = emptyList()
    private var globalNativeAdReady: Method? = null
    private var globalFeedBigCardAdInsert: Method? = null
    private var globalFeedFlowAdInsert: Method? = null

    override fun useDexKit() = true

    override fun initDexKit(): Boolean {
        globalAdManagerChecks = optionalMemberList("GlobalAdManagerChecks") { bridge ->
            bridge.findClass {
                matcher {
                    usingStrings("miglobaladsdk_thememanager", "close ad in setting")
                }
            }.findMethod {
                matcher {
                    modifiers = Modifier.PUBLIC
                    paramTypes("java.lang.String")
                    returnType = "boolean"
                }
            }
        }

        globalNativeAdReady = optionalMember("GlobalNativeAdReady") { bridge ->
            bridge.findClass {
                matcher {
                    usingStrings("NativeAdMgr", "native ad firebase config : ")
                }
            }.findMethod {
                matcher {
                    paramCount = 0
                    returnType = "boolean"
                }
            }.singleOrNull()
        }

        globalFeedBigCardAdInsert = optionalMember("GlobalFeedBigCardAdInsert") { bridge ->
            bridge.findClass {
                matcher {
                    usingStrings("bigcardAdInsert", "flowAdInsert")
                }
            }.findMethod {
                matcher {
                    usingStrings("bigcardAdInsert")
                    returnType = "void"
                }
            }.singleOrNull()
        }

        globalFeedFlowAdInsert = optionalMember("GlobalFeedFlowAdInsert") { bridge ->
            bridge.findClass {
                matcher {
                    usingStrings("bigcardAdInsert", "flowAdInsert")
                }
            }.findMethod {
                matcher {
                    usingStrings("flowAdInsert")
                    returnType = "void"
                }
            }.singleOrNull()
        }

        return true
    }

    override fun init() {
        runCatching {
            DrmManager::class.java.findAllMethods { name("isSupportAd") }.createHooks {
                returnConstant(false)
            }
        }.onFailure {
            XposedLog.e(TAG, it)
        }
        runCatching {
            DrmManager::class.java.findAllMethods { name("setSupportAd") }.createHooks {
                before {
                    if (it.args.size >= 2) {
                        it.args[1] = false
                    }
                }
            }
        }.onFailure {
            XposedLog.e(TAG, it)
        }
        runCatching {
            loadClass("com.android.thememanager.basemodule.ad.model.AdInfoResponse").findMethod { name("isAdValid"); paramCount(1) }
                .createHook {
                    returnConstant(false)
                }
        }.onFailure {
            XposedLog.e(TAG, it)
        }

        removeAds("com.android.thememanager.recommend.view.listview.viewholder.SelfFontItemAdViewHolder")
        removeAds("com.android.thememanager.recommend.view.listview.viewholder.SelfRingtoneItemAdViewHolder")

        // Global ThemeManager ad stack (miglobaladsdk / NativeAdMgr / feed ad insertion)
        globalAdManagerChecks.forEach { method ->
            method.createHook {
                returnConstant(false)
            }
        }
        globalNativeAdReady?.createHook {
            returnConstant(false)
        }
        globalFeedBigCardAdInsert?.createHook {
            before { it.result = null }
        }
        globalFeedFlowAdInsert?.createHook {
            before { it.result = null }
        }
    }

    private fun removeAds(className: String) {
        hookIfClassExists(className) { clazz ->
            Constructors.find(clazz).filterByParamCount(2).first().createHook {
                after {
                    if (it.args[0] != null) {
                        val view = it.args[0] as View
                        val params = FrameLayout.LayoutParams(0, 0)
                        view.layoutParams = params
                        view.visibility = View.GONE
                    }
                }
            }
        }
    }

    // Not every Theme Manager build ships all of these ad classes, so a missing
    // class must only skip its own hook instead of aborting the ones after it.
    private fun hookIfClassExists(className: String, hook: (Class<*>) -> Unit) {
        val clazz = findClassIfExists(className)
        if (clazz == null) {
            XposedLog.w(TAG, packageName, "Skip $className: class not found")
            return
        }

        try {
            hook(clazz)
        } catch (t: Throwable) {
            XposedLog.e(TAG, packageName, "Hook Failed in $className: ", t)
        }
    }
}
