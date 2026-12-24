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
package com.sevtinge.hyperceiler.libhook.rules.camera

import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool.getPackageVersionCode
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import java.lang.reflect.Method
import java.lang.reflect.Modifier

object UnlockLeica : BaseHook() {
    override fun useDexKit() = true

    override fun initDexKit(): Boolean {
        return if (is60Camera) {
            val m1 = unlockMethod1
            val m3 = unlockMethod3
            val m4 = if (m3 != null) unlockMethod4 else emptyList()
            m1 != null || m3 != null || m4.isNotEmpty()
        } else {
            val m2 = unlockMethod2
            val hasGlobal5x = if (m2 == null) {
                val cvSupport = themeCvSupport
                val cvName = themeCvName
                val cvType = themeCvType
                (cvSupport != null && cvName != null) || cvType != null
            } else {
                false
            }
            val m3 = unlockMethod3
            val m4 = if (m3 != null) unlockMethod4 else emptyList()
            m2 != null || hasGlobal5x || m3 != null || m4.isNotEmpty()
        }
    }

    // 这破玩意写了十几个小时，得出的结论是，跨一个大版本就需要改一下特征点
    // 手上只有 5.3 和 6.1 两个版本，其他版本我不保证能解锁
    // 目前兼容到 6.7 版本
    // 2025.5.1 ~ 2026.12.5
    val is60Camera by lazy {
        getPackageVersionCode(lpparam) >= 600000000
    }
    val is63Camera by lazy {
        getPackageVersionCode(lpparam) >= 630040000
    }
    val is64Camera by lazy {
        // 主包表示无法理解米米的行为，6.4 相机的内容和 6.2 一致，除了 CloudWatermark 这个云控内容
        getPackageVersionCode(lpparam) >= 640000000
    }
    val is67Camera by lazy {
        getPackageVersionCode(lpparam) >= 670000000
    }

    private val unlockMethod1 by lazy<Method?> {
        optionalMember<Method>("uM1") {
            // 6.x
            // 6.2 已合并方法，所以改回最初改颜色的方法
            it.findMethod {
                matcher {
                    declaredClass {
                        if (is67Camera) {
                            usingEqStrings("pref_tint_color")
                        } else {
                            usingEqStrings("pref_qc_camera_sharpness_key", "pref_tint_color")
                        }
                    }

                    if (is63Camera && !is64Camera && !is67Camera) {
                        // 相机 6.3.005670.0
                        addInvoke("Landroid/content/Context;->getColor(I)I")
                    } else {
                        addInvoke("Landroid/app/Application;->getColor(I)I")
                    }

                    if (!is67Camera) {
                        modifiers = Modifier.STATIC or Modifier.PUBLIC
                    }
                    returnType = "int"
                }
                // 因为不知道为什么 DexKit 用 addCaller 筛不出 boolean E6.d.k1() 这种没有 modifiers 的方法，就只能这么写了
            }.singleOrNull()?.invokes?.lastOrNull { get ->
                get.returnType?.name == "boolean" && get.paramCount == 0
            }
        }
    }

    private val unlockMethod2 by lazy<Method?> {
        optionalMember<Method>("uM2") {
            // 5.x (CN themeCustomize path)
            it.findMethod {
                matcher {
                    addCaller {
                        addCaller {
                            declaredClass {
                                usingStrings("themeCustomize")
                            }

                            modifiers = Modifier.STATIC
                            paramCount = 1
                            returnType = "void"
                        }
                        returnType = "boolean"
                    }
                    returnType = "int"
                }
            }.lastOrNull()
        }
    }

    private val themeCvSupport by lazy<Method?> {
        // Global MiuiCamera 5.3: MiThemeCompat.<clinit> feature flag gate
        optionalMember<Method>("uMG5_themeCV") {
            it.findMethod {
                matcher {
                    addCaller {
                        declaredClass = "com.android.camera2.compat.theme.MiThemeCompat"
                        name = "<clinit>"
                    }
                    paramCount = 0
                    returnType = "boolean"
                }
            }.singleOrNull()
        }
    }

    private val themeCvName by lazy<Method?> {
        val support = themeCvSupport ?: return@lazy null
        // Global MiuiCamera 5.3: MiThemeCompat.getImpl() theme class suffix
        optionalMember<Method>("uMG5_themeName") {
            it.findMethod {
                matcher {
                    declaredClass = support.declaringClass.name
                    addCaller {
                        declaredClass = "com.android.camera2.compat.theme.MiThemeCompat"
                        name = "getImpl"
                    }
                    paramCount = 0
                    returnType = "java.lang.String"
                }
            }.singleOrNull()
        }
    }

    private val themeCvType by lazy<Method?> {
        val support = themeCvSupport ?: return@lazy null
        // Global MiuiCamera 5.3: CameraSettings.getCvType() CV style feature gate
        optionalMember<Method>("uMG5_cvType") {
            it.findMethod {
                matcher {
                    declaredClass = support.declaringClass.name
                    addCaller {
                        declaredClass = "com.android.camera.CameraSettings"
                        name = "getCvType"
                    }
                    paramCount = 0
                    returnType = "boolean"
                }
            }.singleOrNull()
        }
    }

    private val unlockMethod3 by lazy<Method?> {
        optionalMember<Method>("uM3") {
            if (is60Camera) {
                // 6.x
                it.findMethod {
                    matcher {
                        addCaller {
                            addAnnotation {
                                elementCount(3)
                                usingStrings("!isSupportThemeCV")
                            }

                            returnType = "java.util.List"
                        }

                        returnType = "boolean"
                        paramCount = 0
                    }
                }.singleOrNull()
            } else {
                // 5.x
                it.findMethod {
                    matcher {
                        addCaller {
                            addCaller {
                                addCaller {
                                    declaredClass {
                                        usingStrings("themeCustomize")
                                    }

                                    modifiers = Modifier.STATIC
                                    paramCount = 1
                                    returnType = "void"
                                }
                                returnType = "boolean"
                            }
                            returnType = "boolean"
                        }
                    }
                }.singleOrNull()
            }
        }
    }

    private val unlockMethod4 by lazy<List<Method>> {
        val m3 = unlockMethod3 ?: return@lazy emptyList()
        // 你家最缺德的 ku 就要查重写方法了
        optionalMemberList("uML4") {
            it.findMethod {
                matcher {
                    name = m3.name
                    returnType = "boolean"
                    paramCount = 0

                    declaredClass {
                        anyOf {
                            add { superClass = m3.declaringClass.name }
                            add { superClass { superClass = m3.declaringClass.name } }
                            add { superClass { superClass { superClass = m3.declaringClass.name } } }
                        }
                    }
                }
            }
        }
    }

    override fun init() {
        if (is60Camera) {
            unlockMethod1?.createHook {
                returnConstant(true)
            }
        } else {
            val m2 = unlockMethod2
            if (m2 != null) {
                m2.createHook {
                    returnConstant(0)
                }
            } else {
                val cvSupport = themeCvSupport
                val cvName = themeCvName
                // Hook gate and class name together to prevent MiThemeCompat.IMPL from resolving to null
                if (cvSupport != null && cvName != null) {
                    cvSupport.createHook {
                        returnConstant(true)
                    }
                    cvName.createHook {
                        returnConstant("cv.MiThemeCompatCV")
                    }
                }
                themeCvType?.createHook {
                    returnConstant(true)
                }
            }
        }

        val m3 = unlockMethod3
        if (m3 != null) {
            m3.createHook {
                returnConstant(true)
            }

            runCatching {
                m3.declaringClass.findMethod {
                    name(m3.name.decrementLetters())
                }.createHook {
                    XposedLog.d(
                        TAG,
                        packageName,
                        "uM3: ${m3.name}, uM3-1: ${m3.name.decrementLetters()}"
                    )
                    returnConstant(true)
                }
            }.onFailure {
                XposedLog.w(TAG, packageName, "Skip sibling hook for uM3: ${m3.name}", it)
            }

            unlockMethod4.createHooks {
                returnConstant(true)
            }
        }
    }

    private fun String.decrementLetters() = this.map { c ->
        if (c.isLetter()) (c.code - 1).toChar() else c
    }.joinToString("")
}

