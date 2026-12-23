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
package com.sevtinge.hyperceiler.libhook.rules.home.dock

import com.sevtinge.hyperceiler.libhook.base.BaseHook
import io.github.lingqiqi5211.ezhooktool.core.findMethodOrNull
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import java.util.Collections

object DisableRecentsIcon : BaseHook() {
    override fun init() {
        val providerClass =
            findClassIfExists("com.miui.home.launcher.hotseats.HotSeatsListRecentsAppProvider") ?: return

        providerClass.findMethodOrNull { name("updateFinalRecommendTasks") }?.createHook {
            returnConstant(true)
        }
        providerClass.findMethodOrNull { name("getLimitCount") }?.createHook {
            returnConstant(0)
        }
        providerClass.findMethodOrNull { name("isNeedUpdateRecommend") }?.createHook {
            returnConstant(false)
        }
        providerClass.findMethodOrNull { name("getRecommendApps") }?.createHook {
            returnConstant(Collections.emptyList<Any>())
        }
    }
}
