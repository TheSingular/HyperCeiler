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

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import java.lang.reflect.Method

object Unlock4k60 : BaseHook() {
    override fun useDexKit() = true

    override fun initDexKit(): Boolean {
        return isMethod != null
    }

    private val isMethod by lazy<Method?> {
        optionalMember<Method>("4k60") {
            it.findMethod {
                matcher {
                    paramCount = 3
                    returnType = "boolean"
                    usingNumbers(60)
                    addInvoke("Ljava/util/Iterator;->hasNext()Z")
                }
            }.singleOrNull()
        } ?: optionalMember<Method>("4k60V5") {
            // Global MiuiCamera 5.3: isSupport60FPS iterates custom FPS ranges without literal 60
            it.findMethod {
                matcher {
                    declaredClass = "com.android.camera.data.data.config.ComponentConfigVideoQuality"
                    name = "isSupport60FPS"
                    paramCount = 3
                    returnType = "boolean"
                    addInvoke("Ljava/util/Iterator;->hasNext()Z")
                }
            }.singleOrNull()
        }
    }

    override fun init() {
        isMethod?.createHook {
            returnConstant(true)
        }
    }
}

