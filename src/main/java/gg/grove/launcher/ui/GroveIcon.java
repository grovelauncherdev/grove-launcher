package gg.grove.launcher.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/**
 * A small drawn mark instead of a generic letter avatar: three pines in a
 * rounded tile. The same drawing is used in the window, the splash and the
 * packaged icon.
 */
public final class GroveIcon {

    private GroveIcon() {
    }

    public static BufferedImage create(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0x16201a));
            g.fillRoundRect(0, 0, size, size, size / 4, size / 4);

            g.setColor(new Color(0xc6e6a1));
            g.setStroke(new BasicStroke(Math.max(1f, size / 24f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int ground = (int) (size * 0.76);
            g.drawLine((int) (size * 0.18), ground, (int) (size * 0.82), ground);

            tree(g, size * 0.5, size * 0.18, size * 0.30, size * 0.42, new Color(0xd9f0b8));
            tree(g, size * 0.3, size * 0.34, size * 0.20, size * 0.28, new Color(0x9fc978));
            tree(g, size * 0.7, size * 0.34, size * 0.20, size * 0.28, new Color(0x9fc978));
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void tree(Graphics2D g, double x, double top, double halfWidth, double height, Color color) {
        Path2D path = new Path2D.Double();
        path.moveTo(x, top);
        path.lineTo(x + halfWidth, top + height);
        path.lineTo(x - halfWidth, top + height);
        path.closePath();
        g.setColor(color);
        g.fill(path);
    }
}
