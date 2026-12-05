package gg.grove.launcher.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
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
            g.setPaint(new GradientPaint(
                    0, 0, new Color(0x1b2118),
                    0, size, new Color(0x0b0e09)));
            int arc = Math.round(size * 0.47f);
            g.fillRoundRect(0, 0, size, size, arc, arc);

            Color copper = new Color(0xe7a06e);
            double baseline = size * 0.69;
            double sideHeight = size * 0.36;
            double centerHeight = size * 0.52;

            tree(g, size * 0.295, baseline - sideHeight, size * 0.195, sideHeight, copper);
            tree(g, size * 0.705, baseline - sideHeight, size * 0.195, sideHeight, copper);
            tree(g, size * 0.5, baseline - centerHeight, size * 0.295, centerHeight, copper);

            g.setColor(copper);
            g.setStroke(new BasicStroke(Math.max(1.5f, size / 19.23f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int ground = (int) Math.round(size * 0.775);
            g.drawLine((int) Math.round(size * 0.16), ground, (int) Math.round(size * 0.84), ground);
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
