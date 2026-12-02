/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop;

import androidx.compose.ui.text.font.FontFamily;
import androidx.compose.ui.text.font.FontFamilyResolver_sikioKt;
import androidx.compose.ui.text.font.SkiaFontLoader;
import androidx.compose.ui.text.platform.FontCache;
import org.jetbrains.skia.Data;
import org.jetbrains.skia.FontMgr;
import org.jetbrains.skia.FontMgrWithFallback;
import org.jetbrains.skia.Typeface;
import org.jetbrains.skia.paragraph.TypefaceFontProviderWithFallback;

import java.io.InputStream;

// En Windows la fuente de emojis del sistema no trae banderas, y Compose solo tira de la del
// sistema. Aquí se mete NotoColorEmoji en Skia como respaldo: lo que le falte al sistema lo
// dibuja Noto. En Linux no molesta.
// Va en Java porque lo que hace falta de Compose es internal en Kotlin pero público en el bytecode.
public final class RespaldoEmoji {
    private RespaldoEmoji() {}

    // Si el sistema ya la tiene (Debian con fonts-noto-color-emoji), se usa esa: Skia la lee del
    // disco según hace falta y no ocupa 11 MB de memoria propia
    private static final String[] DEL_SISTEMA = {
        "/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf",
        "/usr/share/fonts/noto/NotoColorEmoji.ttf",
        "/usr/share/fonts/google-noto-color-emoji/NotoColorEmoji.ttf",
    };

    // Si no, la que viene con la app se saca una vez a [carpeta] y se lee de ahí igual
    private static Typeface noto(java.io.File carpeta) throws java.io.IOException {
        for (String r : DEL_SISTEMA) {
            if (new java.io.File(r).isFile()) {
                Typeface t = FontMgr.Companion.getDefault().makeFromFile(r, 0);
                if (t != null) return t;
            }
        }
        try (InputStream in = RespaldoEmoji.class.getResourceAsStream("/fonts/NotoColorEmoji.ttf")) {
            if (in == null) return null;
            byte[] b = in.readAllBytes();
            java.io.File f = new java.io.File(carpeta, "NotoColorEmoji.ttf");
            try {
                if (f.length() != b.length) java.nio.file.Files.write(f.toPath(), b);
                Typeface t = FontMgr.Companion.getDefault().makeFromFile(f.getAbsolutePath(), 0);
                if (t != null) return t;
            } catch (java.io.IOException e) {
                // Sin poder escribir, se usa desde la memoria
            }
            return FontMgr.Companion.getDefault().makeFromData(Data.Companion.makeFromBytes(b, 0, b.length), 0);
        }
    }

    public static FontFamily.Resolver resolutor(java.io.File carpeta) {
        FontCache cache = new FontCache();
        try {
            Typeface t = noto(carpeta);
            if (t != null) {
                TypefaceFontProviderWithFallback p = new TypefaceFontProviderWithFallback();
                p.registerTypeface(t, "Noto Color Emoji");
                new SkiaFontLoader(cache).getFontCollection().setDefaultFontManager(new FontMgrWithFallback(p));
            }
        } catch (Exception e) {
            // Si falla, se sigue con los emojis del sistema
        }
        return FontFamilyResolver_sikioKt.createFontFamilyResolver(cache);
    }
}
