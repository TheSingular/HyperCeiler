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
package com.sevtinge.hyperceiler.libhook.rules.home.folder;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.PaintDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.os.Handler;
import android.view.View;

import androidx.annotation.NonNull;

import com.sevtinge.hyperceiler.common.log.XposedLog;
import com.sevtinge.hyperceiler.common.utils.PrefsBridge;
import com.sevtinge.hyperceiler.libhook.appbase.mihome.HomeBaseHookNew;
import com.sevtinge.hyperceiler.libhook.appbase.mihome.Version;
import com.sevtinge.hyperceiler.libhook.utils.api.ThreadPoolManager;

import io.github.lingqiqi5211.ezhooktool.xposed.common.HookParam;
import io.github.lingqiqi5211.ezhooktool.xposed.java.IMethodHook;

public class FolderShade extends HomeBaseHookNew {

    private Class<?> mWallpaperUtilsCls = null;
    private volatile boolean isLight = false;

    @Version(isPad = false, min = 600000000)
    private void initOS3Hook() {
        hook("com.miui.home.folder.FolderCling", "com.miui.home.folder.FolderView");
    }

    @Override
    public void initBase() {
        hook("com.miui.home.launcher.FolderCling", "com.miui.home.launcher.Folder");
    }

    private void hook(String folderClingClassName, String folderClassName) {
        Class<?> folderClingCls = findClassIfExists(folderClingClassName);
        if (folderClingCls == null) {
            return;
        }
        mWallpaperUtilsCls = findClassIfExists("com.miui.home.launcher.WallpaperUtils");

        IMethodHook hook = new IMethodHook() {
            @Override
            public void after(HookParam param) {
                View folder = (View) param.getThisObject();
                ThreadPoolManager.execute(() -> {
                    try {
                        Context context = folder.getContext();
                        int opt = PrefsBridge.getStringAsInt("prefs_key_home_folder_shade", 0);
                        int level = PrefsBridge.getInt("prefs_key_home_folder_shade_level", 40);

                        if (mWallpaperUtilsCls != null) {
                            try {
                                isLight = (boolean) callStaticMethod(mWallpaperUtilsCls, "hasAppliedLightWallpaper");
                            } catch (Throwable tr) {
                                XposedLog.w(TAG, getPackageName(), "isLight is abnormal", tr);
                            }
                        }

                        Drawable bkg;
                        if (opt == 1) {
                            int bgColor = (isLight ? 0x00ffffff : 0x00000000) | (Math.round(255 * level / 100f) * 0x1000000);
                            bkg = new ColorDrawable(bgColor);
                        } else if (opt == 2) {
                            bkg = getPaintDrawable(level);
                        } else {
                            bkg = null;
                        }
                        new Handler(context.getMainLooper()).post(() -> {
                            PrefsBridge.putHookCache("prefs_key_home_folder_shade", String.valueOf(opt));
                            PrefsBridge.putHookCache("prefs_key_home_folder_shade_level", level);
                            folder.setBackground(bkg);
                        });
                    } catch (Throwable t) {
                        XposedLog.w(TAG, getPackageName(), t);
                    }
                });
            }
        };

        hookAllConstructors(folderClingCls, hook);
        if (findMethodExactIfExists(folderClingCls, "onWallpaperColorChanged") != null) {
            findAndHookMethod(folderClingCls, "onWallpaperColorChanged", hook);
        }
        if (findMethodExactIfExists(folderClingCls, "updateLayout", boolean.class) != null) {
            findAndHookMethod(folderClingCls, "updateLayout", boolean.class, hook);
        }

        Class<?> folderCls = findClassIfExists(folderClassName);
        if (folderCls == null) {
            folderCls = findClassIfExists("com.miui.home.launcher.Folder");
        }
        if (folderCls != null) {
            IMethodHook alphaHook = new IMethodHook() {
                @Override
                public void after(HookParam param) {
                    int opt = PrefsBridge.getStringAsInt("home_folder_shade", 0);
                    if (opt == 1) {
                        return;
                    }
                    Object mLauncher = getObjectField(param.getThisObject(), "mLauncher");
                    if (mLauncher == null) {
                        return;
                    }
                    View folderCling = (View) callMethod(mLauncher, "getFolderCling");
                    if (folderCling == null) {
                        return;
                    }
                    Drawable bkg = folderCling.getBackground();
                    if (bkg != null) {
                        bkg.setAlpha(Math.round((float) param.getArgs()[0] * 255));
                    }
                }
            };

            if (findMethodExactIfExists(folderCls, "setBackgroundAlpha", float.class) != null) {
                findAndHookMethod(folderCls, "setBackgroundAlpha", float.class, alphaHook);
            } else if (findMethodExactIfExists(folderCls, "setContentAlpha", float.class) != null) {
                findAndHookMethod(folderCls, "setContentAlpha", float.class, alphaHook);
            }
        }
    }

    @NonNull
    private PaintDrawable getPaintDrawable(int level) {
        PaintDrawable pd = new PaintDrawable();
        pd.setShape(new RectShape());
        pd.setShaderFactory(new ShapeDrawable.ShaderFactory() {
            @Override
            public Shader resize(int width, int height) {
                int bgColor1 = (isLight ? 0x00ffffff : 0x00000000) | (Math.round(255 / 6f * level / 100f) * 0x1000000);
                int bgColor2 = (isLight ? 0x00ffffff : 0x00000000) | (Math.round(255 * level / 100f) * 0x1000000);
                return new LinearGradient(
                    0, 0, 0, height,
                    new int[]{bgColor1, bgColor2, bgColor2, bgColor1},
                    new float[]{0.0f, 0.25f, 0.65f, 1.0f},
                    Shader.TileMode.CLAMP
                );
            }
        });
        return pd;
    }
}
