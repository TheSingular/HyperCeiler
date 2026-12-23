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
package com.sevtinge.hyperceiler.libhook.rules.soundrecorder

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook
import java.lang.reflect.Method

object UnlockRecordingScene : BaseHook() {
    private var unlockMethod: Method? = null
    private var unlockHdMethod: Method? = null

    private val RECORD_SCENE_KEYS = setOf(
        "support_record_param",
        "support_hd_record_param",
        "support_stereo_record",
    )

    override fun useDexKit() = true

    override fun initDexKit(): Boolean {
        unlockMethod = optionalMember("recordScene") {
            it.findMethod {
                matcher {
                    usingEqStrings("support_record_param")
                    returnType = "boolean"
                }
            }.singleOrNull()
        }
        unlockHdMethod = optionalMember("recordScene2") {
            it.findMethod {
                matcher {
                    usingEqStrings("support_hd_record_param")
                    returnType = "boolean"
                }
            }.singleOrNull()
        }
        return true
    }

    override fun init() {
        unlockMethod?.createHook {
            returnConstant(true)
        }

        unlockHdMethod?.createHook {
            returnConstant(true)
        }

        findAndHookMethod(
            "miui.util.FeatureParser",
            "getBoolean",
            String::class.java,
            Boolean::class.javaPrimitiveType,
            object : IMethodHook {
                override fun before(param: HookParam) {
                    val key = param.args[0] as? String ?: return
                    if (key in RECORD_SCENE_KEYS) param.result = true
                }
            }
        )
    }
}
