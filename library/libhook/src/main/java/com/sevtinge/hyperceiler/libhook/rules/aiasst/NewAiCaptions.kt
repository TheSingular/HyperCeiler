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
package com.sevtinge.hyperceiler.libhook.rules.aiasst

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import com.sevtinge.hyperceiler.libhook.utils.hookapi.tool.AppsTool.getPackageVersionCode
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHooks
import java.lang.reflect.Method
import java.lang.reflect.Modifier

object NewAiCaptions : BaseHook() {
    override fun useDexKit() = true

    private var methodOld: Method? = null
    private var methodNew: Method? = null
    private var methodNewList: List<Method> = emptyList()

    private val mSupportAiSubtitlesUtils by lazy {
        findClassIfExists("com.xiaomi.aiasst.vision.utils.SupportAiSubtitlesUtils")
    }

    val is1140AICaptions by lazy {
        getPackageVersionCode(lpparam) >= 540110140
    }

    override fun initDexKit(): Boolean {
        if (is1140AICaptions) {
            methodNewList = optionalMemberList("AiCaptionsModelNewList") {
                it.findClass {
                    matcher {
                        addEqString("SupportAiSubtitlesUtils")
                    }
                }.findMethod {
                    matcher {
                        // 5.12.1.40 (实际应在 5.11.0.40+ 就改了)
                        // public static java.lang.Boolean m5.a2.m()
                        // public static java.lang.Boolean m5.a2.r()
                        addInvoke {
                            addInvoke {
                                addUsingField("Landroid/os/Build;->DEVICE:Ljava/lang/String;")
                                paramCount = 0
                            }
                            modifiers = Modifier.PUBLIC
                            paramCount = 1
                        }
                        modifiers = Modifier.PUBLIC
                        returnType = "java.lang.Boolean"
                    }
                }
            }
            return methodNewList.isNotEmpty()
        } else if (mSupportAiSubtitlesUtils == null) {
            methodOld = optionalMember("AiCaptionsModel") {
                it.findMethod {
                    matcher {
                        // 5.8.0.20-
                        addEqString("SupportAiSubtitlesUtils")
                        addUsingField("Landroid/os/Build;->DEVICE:Ljava/lang/String;")

                        paramCount = 0
                    }
                }.singleOrNull()
            }
            if (methodOld == null) {
                methodNew = optionalMember("AiCaptionsModelNew") {
                    it.findClass {
                        matcher {
                            addEqString("SupportAiSubtitlesUtils")
                        }
                    }.findMethod {
                        matcher {
                            // 5.9.0.40+
                            addInvoke {
                                addUsingField("Landroid/os/Build;->DEVICE:Ljava/lang/String;")
                                paramCount = 0
                            }

                            addInvoke("Ljava/util/Set;->iterator()Ljava/util/Iterator;")
                        }
                    }.singleOrNull()
                }
            }
            return methodOld != null || methodNew != null
        }
        return true
    }

    override fun init() {
        if (is1140AICaptions) {
            if (methodNewList.isNotEmpty()) {
                methodNewList.createHooks {
                    returnConstant(true)
                }
            }
        } else if (mSupportAiSubtitlesUtils == null) {
            val target = methodOld ?: methodNew
            target?.createHook {
                returnConstant(true)
            }
        } else {
            runCatching {
                mSupportAiSubtitlesUtils.findMethod {
                    name("isSupportAiSubtitles")
                }.createHook {
                    returnConstant(true)
                }

                mSupportAiSubtitlesUtils.findMethod {
                    name("isSupportOfflineAiSubtitles")
                }.createHook {
                    returnConstant(true)
                }

            }
        }
    }
}

