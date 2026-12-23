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
package com.sevtinge.hyperceiler.libhook.rules.securitycenter.other

import android.view.View
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method

object LockOneHundredPoints : BaseHook() {
    override fun useDexKit() = true

    private var scoreOld: Method? = null
    private var score: Method? = null
    private var score3: Method? = null
    private var addRiskApp: Method? = null

    override fun initDexKit(): Boolean {
        scoreOld = optionalMember("LockOneHundredPoints1") {
            it.findClass {
                matcher {
                    className = "com.miui.securityscan.scanner.ScoreManager"
                }
            }.findMethod {
                matcher {
                    addUsingString("getMinusPredictScore", StringMatchType.Contains)
                    returnType = "int"
                }
            }.singleOrNull()
        }

        score = optionalMember("LockOneHundredPoints2") {
            it.findClass {
                matcher {
                    className = "com.miui.securityscan.scanner.ScoreManager"
                }
            }.findMethod {
                matcher {
                    usingNumbers(41, 100, 0)
                    returnType = "int"
                }
            }.singleOrNull()
        }

        score3 = optionalMember("LockOneHundredPointsField") {
            it.findClass {
                matcher {
                    className = "com.miui.securityscan.scanner.ScoreManager"
                }
            }.findMethod {
                matcher {
                    addUsingField {
                        type = "java.util.Map"
                    }
                    addInvoke {
                        addUsingField {
                            type = "int"
                        }
                        returnType = "int"
                    }
                }
            }.singleOrNull()
        }

        addRiskApp = optionalMember("AddRiskApp") {
            it.findClass {
                matcher {
                    className = "com.miui.securityscan.scanner.ScoreManager"
                }
            }.findMethod {
                matcher {
                    addInvoke("Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z")
                    paramCount = 1
                    returnType = "void"
                }
            }.singleOrNull()
        }

        return true
    }

    override fun init() {
        runCatching {
            findClassIfExists("com.miui.securityscan.ui.main.MainContentFrame")
                ?.findMethod { name("onClick"); parameterTypes(View::class.java) }
                ?.createHook {
                    returnConstant(null)
                }
        }.onFailure {
            XposedLog.e(TAG, lpparam.packageName, "LockOneHundredPoints MainContentFrame hook Failed: $it")
        }

        scoreOld?.let { method ->
            runCatching {
                method.createHook {
                    returnConstant(0)
                }
            }.onFailure {
                XposedLog.e(TAG, lpparam.packageName, "LockOneHundredPoints scoreOld hook Failed: $it")
            }
        }
        score?.let { method ->
            runCatching {
                method.createHook {
                    returnConstant(100)
                }
            }.onFailure {
                XposedLog.e(TAG, lpparam.packageName, "LockOneHundredPoints score hook Failed: $it")
            }
        }
        score3?.let { method ->
            runCatching {
                method.createHook {
                    returnConstant(true)
                }
            }.onFailure {
                XposedLog.e(TAG, lpparam.packageName, "LockOneHundredPoints score3 hook Failed: $it")
            }
        }
        addRiskApp?.let { method ->
            runCatching {
                method.createHook {
                    returnConstant(null)
                }
            }.onFailure {
                XposedLog.e(TAG, lpparam.packageName, "LockOneHundredPoints addRiskApp hook Failed: $it")
            }
        }
    }
}

