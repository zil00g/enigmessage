// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zil00g <zil00g@protonmail.com>

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Icono de Enigmessage: una cebolla (las capas de Tor) que a la vez es un bocadillo de chat,
 * con el ojo de una cerradura en el centro. Una sola forma, tres ideas: privacidad, mensajes, cifrado.
 *
 * Uso: java tools/IconGen.java <carpeta escritorio> <carpeta res de Android>
 */
public class IconGen {
    static final Color NIGHT_TOP = new Color(0x26305C), NIGHT_BOTTOM = new Color(0x111633);
    static final Color ONION_LIGHT = new Color(0xB993FF), ONION_DARK = new Color(0x6A35D9);
    static final Color LAYER_1 = new Color(0x8F5CF0), LAYER_2 = new Color(0xA77BFF);

    public static void main(String[] args) throws Exception {
        File desktop = new File(args.length > 0 ? args[0] : "desktop/icons");
        File androidRes = args.length > 1 ? new File(args[1]) : null;
        desktop.mkdirs();

        Map<Integer, byte[]> pngs = new LinkedHashMap<>();
        for (int s : new int[]{16, 24, 32, 48, 64, 128, 256, 512}) {
            byte[] png = png(full(s));
            pngs.put(s, png);
            write(new File(desktop, "icon-" + s + ".png"), png);
        }
        writeIco(new File(desktop, "enigmessage.ico"), List.of(16, 24, 32, 48, 64, 256), pngs);

        if (androidRes != null) {
            // Icono adaptativo: 108 dp, con la marca dentro de la zona segura (66 dp centrales)
            Map<String, Integer> densities = Map.of("mdpi", 108, "hdpi", 162, "xhdpi", 216, "xxhdpi", 324, "xxxhdpi", 432);
            for (var d : densities.entrySet()) {
                File dir = new File(androidRes, "mipmap-" + d.getKey());
                dir.mkdirs();
                write(new File(dir, "ic_launcher_foreground.png"), png(adaptive(d.getValue(), false)));
                write(new File(dir, "ic_launcher_monochrome.png"), png(adaptive(d.getValue(), true)));
                write(new File(dir, "ic_launcher_background.png"), png(background(d.getValue())));
            }
        }
    }

    // ---------------- Dibujo ----------------

    /** Icono completo (escritorio): fondo redondeado + marca. */
    static BufferedImage full(int size) {
        return render(size, (g, u) -> {
            RoundRectangle2D bg = new RoundRectangle2D.Double(3 * u, 3 * u, 94 * u, 94 * u, 24 * u, 24 * u);
            g.setPaint(new GradientPaint(0, (float) (3 * u), NIGHT_TOP, 0, (float) (97 * u), NIGHT_BOTTOM));
            g.fill(bg);
            // Luz suave desde arriba, sin bordes
            Shape clip = g.getClip();
            g.setClip(bg);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(50 * u, 0), (float) (75 * u),
                new float[]{0f, 1f}, new Color[]{new Color(255, 255, 255, 38), new Color(255, 255, 255, 0)}));
            g.fill(bg);
            g.setClip(clip);
            mark(g, u, 50, 52, 1.0, size >= 32, false);
        });
    }

    static BufferedImage adaptive(int size, boolean mono) {
        // La marca ocupa ~60 % del lienzo de 108 dp para quedar dentro de la máscara del lanzador
        return render(size, (g, u) -> mark(g, u, 50, 51, 0.56, true, mono));
    }

    static BufferedImage background(int size) {
        return render(size, (g, u) -> {
            g.setPaint(new GradientPaint(0, 0, NIGHT_TOP, 0, (float) (100 * u), NIGHT_BOTTOM));
            g.fill(new Rectangle2D.Double(0, 0, 100 * u, 100 * u));
        });
    }

    /** La cebolla-bocadillo con capas y cerradura, centrada en (cx, cy) y escalada por k. */
    static void mark(Graphics2D g, double u, double cx, double cy, double k, boolean layers, boolean mono) {
        AffineTransform saved = g.getTransform();
        g.translate(cx * u, cy * u);
        g.scale(k * u, k * u);
        // Coordenadas locales: la marca mide unos 70 de alto, centrada en el origen

        Shape onion = onion(1.0);
        if (!mono) {
            g.setPaint(new Color(0, 0, 0, 70));          // sombra
            g.fill(AffineTransform.getTranslateInstance(0, 2.2).createTransformedShape(onion));
            g.setPaint(new GradientPaint(0, -36, ONION_LIGHT, 0, 34, ONION_DARK));
        } else {
            g.setPaint(Color.WHITE);
        }
        g.fill(onion);

        if (layers && !mono) {
            // Capas interiores, cada una un poco más clara: el "enrutamiento cebolla"
            g.setStroke(new BasicStroke(2.6f));
            g.setPaint(new Color(255, 255, 255, 70));
            g.draw(layer(0.72));
            g.setPaint(new Color(255, 255, 255, 95));
            g.draw(layer(0.46));
        }

        // Ojo de cerradura en el centro del bulbo
        Path2D keyhole = new Path2D.Double();
        keyhole.append(new Ellipse2D.Double(-5.4, -3.2, 10.8, 10.8), false);
        keyhole.moveTo(-2.4, 5.5);
        keyhole.lineTo(2.4, 5.5);
        keyhole.lineTo(4.0, 16.5);
        keyhole.quadTo(0, 18.2, -4.0, 16.5);
        keyhole.closePath();
        if (mono) {
            Composite c = g.getComposite();
            g.setComposite(AlphaComposite.Clear);
            g.fill(keyhole);
            g.setComposite(c);
        } else {
            g.setPaint(new Color(0x1A1440));
            g.fill(AffineTransform.getTranslateInstance(0, 0.8).createTransformedShape(keyhole));
            g.setPaint(Color.WHITE);
            g.fill(keyhole);
        }
        g.setTransform(saved);
    }

    /** Silueta: bulbo de cebolla con la punta arriba y el piquito de bocadillo abajo a la izquierda. */
    static Shape onion(double s) {
        Path2D p = new Path2D.Double();
        p.moveTo(0, -38 * s);                                                   // punta
        p.curveTo(4 * s, -30 * s, 30 * s, -22 * s, 30 * s, 2 * s);              // hombro derecho
        p.curveTo(30 * s, 21 * s, 17 * s, 33 * s, 0, 33 * s);                   // panza derecha
        p.lineTo(-12 * s, 33 * s);
        p.curveTo(-16 * s, 37 * s, -22 * s, 40 * s, -27 * s, 40 * s);           // piquito del bocadillo
        p.curveTo(-24 * s, 36 * s, -23 * s, 31 * s, -24 * s, 27 * s);
        p.curveTo(-28 * s, 21 * s, -30 * s, 12 * s, -30 * s, 2 * s);            // panza izquierda
        p.curveTo(-30 * s, -22 * s, -4 * s, -30 * s, 0, -38 * s);               // hombro izquierdo
        p.closePath();
        return p;
    }

    /** Capa interior: la misma forma de cebolla sin piquito, más pequeña y algo más baja. */
    static Shape layer(double s) {
        Path2D p = new Path2D.Double();
        double dy = (1 - s) * 6;
        p.moveTo(0, -38 * s + dy);
        p.curveTo(4 * s, -30 * s + dy, 30 * s, -22 * s + dy, 30 * s, 2 * s + dy);
        p.curveTo(30 * s, 21 * s + dy, 17 * s, 33 * s + dy, 0, 33 * s + dy);
        p.curveTo(-17 * s, 33 * s + dy, -30 * s, 21 * s + dy, -30 * s, 2 * s + dy);
        p.curveTo(-30 * s, -22 * s + dy, -4 * s, -30 * s + dy, 0, -38 * s + dy);
        p.closePath();
        return p;
    }

    // ---------------- Utilidades ----------------

    interface Painter { void paint(Graphics2D g, double unit); }

    /** Dibuja a 4x y reduce: bordes limpios también en los tamaños pequeños. */
    static BufferedImage render(int size, Painter painter) {
        int big = Math.max(size * 4, 256);
        BufferedImage img = new BufferedImage(big, big, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        painter.paint(g, big / 100.0);
        g.dispose();
        BufferedImage small = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D s = small.createGraphics();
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

    /** ICO con imágenes PNG dentro (Windows Vista y posteriores). */
    static void writeIco(File file, List<Integer> sizes, Map<Integer, byte[]> pngs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer header = ByteBuffer.allocate(6 + 16 * sizes.size()).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.size());
        int offset = 6 + 16 * sizes.size();
        for (int s : sizes) {
            byte[] png = pngs.get(s);
            header.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)).put((byte) 0).put((byte) 0)
                .putShort((short) 1).putShort((short) 32).putInt(png.length).putInt(offset);
            offset += png.length;
        }
        out.write(header.array());
        for (int s : sizes) out.write(pngs.get(s));
        write(file, out.toByteArray());
    }
}
