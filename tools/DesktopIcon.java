// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zil00g <zil00g@protonmail.com>
// Icono de escritorio (Windows/Debian) con el MISMO aspecto que el de Android:
// la silueta blanca sobre un morado liso, en cuadrado de esquinas redondeadas.
// Uso: java tools/DesktopIcon.java <emblema-1024.png> <carpeta desktop/icons> <resources/icon.png>
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

public class DesktopIcon {
    static final Color MORADO = new Color(0x6C3EA2);

    public static void main(String[] a) throws Exception {
        BufferedImage em = ImageIO.read(new File(a[0]));
        File iconsDir = new File(a[1]); iconsDir.mkdirs();
        File resIcon = new File(a[2]);

        int[] sizes = {16, 24, 32, 48, 64, 128, 256, 512};
        Map<Integer, byte[]> pngs = new LinkedHashMap<>();
        for (int s : sizes) {
            byte[] png = png(render(em, s));
            pngs.put(s, png);
            write(new File(iconsDir, "icon-" + s + ".png"), png);
        }
        write(new File(iconsDir, "enigmessage.png"), pngs.get(512));
        write(resIcon, pngs.get(512));
        writeIco(new File(iconsDir, "enigmessage.ico"), List.of(16, 24, 32, 48, 64, 128, 256), pngs);
        System.out.println("Icono de escritorio regenerado (fondo morado, como Android).");
    }

    /** Fondo morado liso redondeado + emblema centrado, renderizado a 4x y reducido para bordes limpios. */
    static BufferedImage render(BufferedImage em, int size) {
        int big = Math.max(size * 4, 512);
        BufferedImage img = new BufferedImage(big, big, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        double u = big / 100.0;
        RoundRectangle2D bg = new RoundRectangle2D.Double(3 * u, 3 * u, 94 * u, 94 * u, 22 * u, 22 * u);
        g.setColor(MORADO);
        g.fill(bg);
        // emblema al ~80 % del lienzo, centrado
        int target = (int) Math.round(big * 0.80);
        double k = (double) target / Math.max(em.getWidth(), em.getHeight());
        int w = (int) Math.round(em.getWidth() * k), h = (int) Math.round(em.getHeight() * k);
        g.drawImage(em.getScaledInstance(w, h, Image.SCALE_SMOOTH), (big - w) / 2, (big - h) / 2, null);
        g.dispose();
        BufferedImage small = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D s = small.createGraphics();
        s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        s.drawImage(img.getScaledInstance(size, size, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        s.dispose();
        return small;
    }

    static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static void write(File f, byte[] data) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
    }

    static void writeIco(File file, List<Integer> sizes, Map<Integer, byte[]> pngs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer h = ByteBuffer.allocate(6 + 16 * sizes.size()).order(ByteOrder.LITTLE_ENDIAN);
        h.putShort((short) 0).putShort((short) 1).putShort((short) sizes.size());
        int offset = 6 + 16 * sizes.size();
        for (int s : sizes) {
            byte[] png = pngs.get(s);
            h.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)).put((byte) 0).put((byte) 0)
                .putShort((short) 1).putShort((short) 32).putInt(png.length).putInt(offset);
            offset += png.length;
        }
        out.write(h.array());
        for (int s : sizes) out.write(pngs.get(s));
        write(file, out.toByteArray());
    }
}
