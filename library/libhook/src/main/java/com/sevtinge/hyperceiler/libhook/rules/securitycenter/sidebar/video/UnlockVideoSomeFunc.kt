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
package com.sevtinge.hyperceiler.libhook.rules.securitycenter.sidebar.video

import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.common.utils.PrefsBridge
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method

object UnlockVideoSomeFunc : BaseHook() {
    override fun useDexKit() = true

    private var videoEffectClass: Class<*>? = null
    private var aisGlobal: Method? = null
    private var aisPkg: Method? = null
    private var vppGlobal: Method? = null
    private var vppPkg: Method? = null
    private var frcGlobal: Method? = null
    private var frcPkg: Method? = null

    private val memc by lazy {
        // 动态画面补偿
        PrefsBridge.getBoolean("security_center_unlock_memc")
    }
    private val enhance by lazy {
        // 影像轮廓增强
        PrefsBridge.getBoolean("security_center_unlock_enhance_contours")
    }
    private val resolution by lazy {
        // 极清播放
        PrefsBridge.getBoolean("security_center_unlock_s_resolution")
    }

    override fun initDexKit(): Boolean {
        val effectClass = optionalMember<Class<*>>("videoEffectClass") { bridge ->
            bridge.findClass {
                matcher {
                    addUsingString("ro.vendor.media.video.frc.support", StringMatchType.Equals)
                }
            }.singleOrNull()
        }
        videoEffectClass = effectClass
        if (effectClass == null) {
            return false
        }
        val className = effectClass.name

        if (resolution) {
            val ais = optionalMember<Method>("aisGlobal") { bridge ->
                bridge.findMethod {
                    matcher {
                        declaredClass = className
                        usingEqStrings("debug.config.media.video.ais.support")
                        paramCount = 0
                        returnType = "boolean"
                    }
                }.singleOrNull()
            }
            aisGlobal = ais
            aisPkg = ais?.let { target ->
                optionalMember("aisPkg") { bridge ->
                    bridge.findMethod {
                        matcher {
                            declaredClass = className
                            paramTypes("java.lang.String")
                            returnType = "boolean"
                            addInvoke {
                                declaredClass = target.declaringClass.name
                                name = target.name
                                paramCount = 0
                                returnType = "boolean"
                            }
                        }
                    }.singleOrNull()
                }
            }
        }

        if (enhance) {
            val vppProp = optionalMember<Method>("vppProp") { bridge ->
                bridge.findMethod {
                    matcher {
                        declaredClass = className
                        usingEqStrings("ro.vendor.media.video.vpp.support")
                        paramCount = 0
                        returnType = "boolean"
                    }
                }.singleOrNull() ?: bridge.findMethod {
                    matcher {
                        declaredClass = className
                        usingEqStrings("debug.config.media.video.aie.support")
                        paramCount = 0
                        returnType = "boolean"
                    }
                }.singleOrNull()
            }
            val vpp = vppProp?.let { prop ->
                optionalMember<Method>("vppGlobal") { bridge ->
                    bridge.findMethod {
                        matcher {
                            declaredClass = className
                            paramCount = 0
                            returnType = "boolean"
                            addInvoke {
                                declaredClass = prop.declaringClass.name
                                name = prop.name
                                paramCount = 0
                                returnType = "boolean"
                            }
                        }
                    }.singleOrNull()
                } ?: prop
            }
            vppGlobal = vpp
            vppPkg = vpp?.let { target ->
                optionalMember("vppPkg") { bridge ->
                    bridge.findMethod {
                        matcher {
                            declaredClass = className
                            paramTypes("java.lang.String")
                            returnType = "boolean"
                            addInvoke {
                                declaredClass = target.declaringClass.name
                                name = target.name
                                paramCount = 0
                                returnType = "boolean"
                            }
                        }
                    }.singleOrNull()
                }
            }
        }

        if (memc) {
            val frcProp = optionalMember<Method>("frcProp") { bridge ->
                bridge.findMethod {
                    matcher {
                        declaredClass = className
                        usingEqStrings("ro.vendor.media.video.frc.support")
                        paramCount = 0
                        returnType = "boolean"
                    }
                }.singleOrNull()
            }
            val frc = frcProp?.let { prop ->
                optionalMember<Method>("frcGlobal") { bridge ->
                    bridge.findMethod {
                        matcher {
                            declaredClass = className
                            paramCount = 0
                            returnType = "boolean"
                            addInvoke {
                                declaredClass = prop.declaringClass.name
                                name = prop.name
                                paramCount = 0
                                returnType = "boolean"
                            }
                        }
                    }.singleOrNull()
                } ?: prop
            }
            frcGlobal = frc
            frcPkg = frc?.let { target ->
                optionalMember("frcPkg") { bridge ->
                    bridge.findMethod {
                        matcher {
                            declaredClass = className
                            paramTypes("java.lang.String")
                            returnType = "boolean"
                            addInvoke {
                                declaredClass = target.declaringClass.name
                                name = target.name
                                paramCount = 0
                                returnType = "boolean"
                            }
                        }
                    }.singleOrNull()
                }
            }
        }

        return true
    }

    override fun init() {
        val hooked = mutableSetOf<Method>()
        if (memc) {
            hookTarget("MEMC global", frcGlobal, hooked)
            hookTarget("MEMC pkg", frcPkg, hooked)
        }
        if (resolution) {
            hookTarget("SuperResolution global", aisGlobal, hooked)
            hookTarget("SuperResolution pkg", aisPkg, hooked)
        }
        if (enhance) {
            hookTarget("EnhanceContours global", vppGlobal, hooked)
            hookTarget("EnhanceContours pkg", vppPkg, hooked)
        }
        if (hooked.isEmpty()) {
            XposedLog.w(TAG, packageName, "UnlockVideoSomeFunc: no video effect gate methods matched")
        }
    }

    private fun hookTarget(label: String, method: Method?, hooked: MutableSet<Method>) {
        if (method == null || !hooked.add(method)) return
        XposedLog.d(TAG, packageName, "UnlockVideoSomeFunc hooking $label: $method")
        method.createHook {
            returnConstant(true)
        }
    }
}
