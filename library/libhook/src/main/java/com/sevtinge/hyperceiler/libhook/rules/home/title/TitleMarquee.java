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
package com.sevtinge.hyperceiler.libhook.rules.home.title;

import static com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.Miui.isPad;

import android.text.TextUtils;
import android.widget.TextView;

import com.sevtinge.hyperceiler.libhook.appbase.mihome.HomeBaseHookNew;
import com.sevtinge.hyperceiler.libhook.appbase.mihome.Version;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class TitleMarquee extends HomeBaseHookNew {

    private static void applyMarquee(TextView titleView, boolean postSelect) {
        if (titleView == null) {
            return;
        }
        titleView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleView.setHorizontalFadingEdgeEnabled(true);
        titleView.setSingleLine();
        titleView.setMarqueeRepeatLimit(-1);
        titleView.setHorizontallyScrolling(true);
        if (postSelect) {
            titleView.post(() -> titleView.setSelected(true));
        } else {
            titleView.setSelected(true);
        }
    }

    private void hookCommon(boolean postOnInflate) {
        Class<?> itemIconClass = findClassIfExists("com.miui.home.launcher.ItemIcon");
        Class<?> shortcutIconClass = findClassIfExists("com.miui.home.launcher.ShortcutIcon");

        if (itemIconClass != null && findMethodExactIfExists(itemIconClass, "onFinishInflate") != null) {
            findAndHookMethod(itemIconClass, "onFinishInflate", new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    TextView titleView = null;
                    if (findFieldIfExists(param.getThisObject().getClass(), "mTitleView") != null) {
                        Object fieldValue = getObjectField(param.getThisObject(), "mTitleView");
                        if (fieldValue instanceof TextView tv) {
                            titleView = tv;
                        }
                    } else if (param.getThisObject() instanceof TextView tv) {
                        titleView = tv;
                    }
                    applyMarquee(titleView, postOnInflate);
                }
            });
        }

        if (shortcutIconClass != null && findMethodExactIfExists(shortcutIconClass, "setTitle", CharSequence.class) != null) {
            findAndHookMethod(shortcutIconClass, "setTitle", CharSequence.class, new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    if (param.getThisObject() instanceof TextView titleView) {
                        applyMarquee(titleView, true);
                    }
                }
            });
        }
    }

    @Version(isPad = true, min = 450000000)
    private void initPadHook() {
        hookCommon(false);
    }

    @Override
    public void initBase() {
        if (isPad()) {
            initPadHook();
            return;
        }
        hookCommon(true);
    }
}
