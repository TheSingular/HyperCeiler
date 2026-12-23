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
import org.json.JSONObject
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method
import java.lang.reflect.Modifier

// thank HolyBear
object CloudWatermark : BaseHook() {

    val is63Camera by lazy {
        getPackageVersionCode(lpparam) >= 630000000
    }

    private var cloudOld: Method? = null
    private var cloudMethod: Method? = null
    private var cloudDelete: Method? = null

    override fun useDexKit() = true

    override fun initDexKit(): Boolean {
        if (is63Camera) {
            cloudMethod = findCloudMethod()
            if (cloudMethod == null) {
                cloudOld = findCloudOld()
            }
        } else {
            cloudOld = findCloudOld()
            if (cloudOld == null) {
                cloudMethod = findCloudMethod()
            }
        }
        // 仅支持 6.2 及以上版本，用于阻止删除已有的水印内容
        cloudDelete = optionalMember("deleteCloud") {
            it.findClass {
                matcher {
                    addUsingString("watermark_enable", StringMatchType.Equals)
                }
            }.findMethod {
                matcher {
                    addInvoke("Ljava/util/List;->isEmpty()Z")
                    addInvoke("Ljava/lang/Boolean;->booleanValue()Z")
                    returnType = "void"
                }
            }.singleOrNull()
        }
        return true
    }

    private fun findCloudOld(): Method? {
        // 仅支持 6.2 版本，用于强制获取云下发的新水印内容
        return optionalMember("cloudOld") {
            it.findMethod {
                searchPackages("com.xiaomi.camera")
                matcher {
                    addInvoke {
                        modifiers = Modifier.FINAL
                        paramTypes(Long::class.java)
                        returnType = "boolean"
                    }
                    returnType = "boolean"
                }
            }.singleOrNull()
        }
    }

    private fun findCloudMethod(): Method? {
        // 仅支持 6.3 及以上版本，用于强制获取云下发的新水印内容
        return optionalMember("cloudMethod") {
            it.findMethod {
                searchPackages("com.xiaomi.camera")
                matcher {
                    addUsingField("Landroid/os/Build;->DEVICE:Ljava/lang/String;")
                    returnType = "boolean"
                    modifiers = Modifier.FINAL
                }
            }.singleOrNull()
        }
    }

    override fun init() {
        val targetCloud = if (is63Camera) {
            cloudMethod ?: cloudOld
        } else {
            cloudOld ?: cloudMethod
        }
        if (targetCloud != null) {
            runCatching {
                targetCloud.createHook {
                    returnConstant(true)
                }
            }.onFailure {
                XposedLog.d(TAG, packageName, "maybe not support this version")
            }
        } else {
            XposedLog.d(TAG, packageName, "maybe not support this version")
        }

        val targetDelete = cloudDelete
        if (targetDelete != null) {
            runCatching {
                targetDelete.createHook {
                    before {
                        it.result = null
                    }
                }
            }.onFailure {
                XposedLog.w(TAG, packageName, "hook deleteCloud failed, maybe not support this version")
            }
        } else {
            XposedLog.w(TAG, packageName, "hook deleteCloud failed, maybe not support this version")
        }

        JSONObject::class.java.findMethod {
            name("optJSONObject")
        }.createHook {
            before {
                // 忽略时间和机型限制
                val limitation = it.args[0] as? String ?: return@before
                if (limitation.contains("limitation")) {
                    XposedLog.d(TAG, packageName, "block limitation optJSONObject")
                    it.result = null
                }
            }
        }
    }
}

