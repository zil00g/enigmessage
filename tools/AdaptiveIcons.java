// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zil00g <zil00g@protonmail.com>
// Genera las capas del icono adaptativo de Android a partir de los PNG del icono nuevo:
//   foreground = emblema detallado (noche), monochrome = silueta (mono blanco), background = morado.
// Uso: java tools/AdaptiveIcons.java <noche-1024.png> <mono-blanco-1024.png> <carpeta res>
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

public class AdaptiveIcons {
    // Lienzo adaptativo = 108 dp; la marca debe caber en la zona segura (~66 dp centrales).
    static final Map<String,Integer> DENS = new LinkedHashMap<>();
    static {
        DENS.put("mdpi",108); DENS.put("hdpi",162); DENS.put("xhdpi",216); DENS.put("xxhdpi",324); DENS.put("xxxhdpi",432);
    }
    static final Color MORADO = new Color(0x6C3EA2);

    public static void main(String[] a) throws Exception {
        BufferedImage fg = ImageIO.read(new File(a[0]));   // emblema a color
        BufferedImage mono = ImageIO.read(new File(a[1])); // silueta blanca
        File res = new File(a[2]);
        for (var e : DENS.entrySet()) {
            int s = e.getValue();
            File dir = new File(res, "mipmap-" + e.getKey()); dir.mkdirs();
            ImageIO.write(centered(fg, s, 0.74), "png", new File(dir, "ic_launcher_foreground.png"));
            ImageIO.write(centered(mono, s, 0.74), "png", new File(dir, "ic_launcher_monochrome.png"));
            ImageIO.write(background(s), "png", new File(dir, "ic_launcher_background.png"));
        }
        // Vista previa (cómo se verá enmascarado en círculo), para revisar
        BufferedImage prev = new BufferedImage(432,432,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = prev.createGraphics();
        hints(g);
        g.setClip(new java.awt.geom.Ellipse2D.Float(0,0,432,432));
        g.drawImage(background(432),0,0,null);
        g.drawImage(centered(fg,432,0.74),0,0,null);
        g.dispose();
        ImageIO.write(prev,"png",new File("/tmp/adaptive-preview.png"));
        System.out.println("OK + vista previa en /tmp/adaptive-preview.png");
    }

    /** Dibuja [src] escalado a [frac] del lienzo [size], centrado, sobre transparente. */
    static BufferedImage centered(BufferedImage src, int size, double frac) {
        int target = (int)Math.round(size * frac);
        // conserva proporción
        double k = (double)target / Math.max(src.getWidth(), src.getHeight());
        int w = (int)Math.round(src.getWidth()*k), h = (int)Math.round(src.getHeight()*k);
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics(); hints(g);
        g.drawImage(src.getScaledInstance(w, h, Image.SCALE_SMOOTH), (size-w)/2, (size-h)/2, null);
        g.dispose();
        return out;
    }

    static BufferedImage background(int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics(); hints(g);
        g.setColor(MORADO);
        g.fillRect(0,0,size,size);
        g.dispose();
        return out;
    }

    static void hints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }
}
