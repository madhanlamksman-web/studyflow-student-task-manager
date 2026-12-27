import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Generates the PWA PNG icons (192x192 and 512x512) from the same design as
 * static/icon.svg: indigo-to-purple rounded square with a white check.
 * Run during the Docker build so the PNGs exist even though the GitHub
 * snapshot upload is text-only. Usage: java scripts/GenerateIcons.java [outDir]
 */
public class GenerateIcons {
    public static void main(String[] args) throws Exception {
        String outDir = args.length > 0 ? args[0] : "src/main/resources/static";
        new File(outDir).mkdirs();
        for (int size : new int[]{192, 512}) {
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double s = size / 100.0;
            // Full-bleed background (maskable-safe), gradient like icon.svg.
            g.setPaint(new GradientPaint(0, 0, new Color(0x63, 0x66, 0xf1),
                    size, size, new Color(0xa8, 0x55, 0xf7)));
            g.fill(new RoundRectangle2D.Double(0, 0, size, size, 24 * s, 24 * s));
            // White check mark, same points as icon.svg (28,52)-(44,68)-(74,34).
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke((float) (11 * s), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawPolyline(
                    new int[]{(int) (28 * s), (int) (44 * s), (int) (74 * s)},
                    new int[]{(int) (52 * s), (int) (68 * s), (int) (34 * s)}, 3);
            g.dispose();
            File out = new File(outDir, "icon-" + size + ".png");
            if (!ImageIO.write(img, "png", out)) throw new IllegalStateException("PNG write failed: " + out);
            System.out.println("Wrote " + out.getPath() + " (" + size + "x" + size + ")");
        }
    }
}
