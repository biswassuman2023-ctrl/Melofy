import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Takes the maintainer's mascot, painted on black, apart for the app: its body without eyes, its
 * eyes, and its glow. Run with `java MascotLayers.java mascot-source.jpg <res>/drawable-nodpi`.
 *
 * Nothing is redrawn. On black, how bright the glow is says how solid it is, so its transparency is
 * recovered exactly; everything inside the outline is solid. Behind the eyes, which must be able to
 * shut, the face's own colours are carried on from round them.
 */
class MascotLayers {
    static final int X = 168, Y = 164, W = 432, H = 500;
    /** Left, top, right and bottom of each eye's room, in the crop. */
    static final int[][] EYES = {{94, 222, 172, 304}, {176, 218, 260, 304}};
    static final int EYE_X = 88, EYE_Y = 214, EYE_W = 176, EYE_H = 96;

    public static void main(String[] args) throws Exception {
        BufferedImage source = ImageIO.read(new File(args[0]));
        double[][][] c = new double[H][W][3];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int p = source.getRGB(x + X, y + Y);
            c[y][x] = new double[]{p >> 16 & 255, p >> 8 & 255, p & 255};
        }
        boolean[][] solid = solid(c);
        double[][] eye = eyes(c);
        write(body(c, solid), new File(args[1], "mascot_body.png"));
        BufferedImage eyes = new BufferedImage(EYE_W, EYE_H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < EYE_H; y++) for (int x = 0; x < EYE_W; x++) eyes.setRGB(x, y, (int) Math.round(eye[y + EYE_Y][x + EYE_X] * 255) << 24 | 0xFEFEFE);
        write(eyes, new File(args[1], "mascot_eyes.png"));
        write(glow(source), new File(args[1], "mascot_glow.png"));
    }

    static double top(double[] p) { return Math.max(p[0], Math.max(p[1], p[2])); }

    /** Everything the dark outside can't reach. */
    static boolean[][] solid(double[][][] c) {
        boolean[][] out = new boolean[H][W];
        ArrayDeque<int[]> next = new ArrayDeque<>();
        next.add(new int[]{0, 0});
        out[0][0] = true;
        while (!next.isEmpty()) {
            int[] at = next.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int y = at[0] + d[0], x = at[1] + d[1];
                if (y < 0 || x < 0 || y >= H || x >= W || out[y][x] || top(c[y][x]) >= 205) continue;
                out[y][x] = true;
                next.add(new int[]{y, x});
            }
        }
        boolean[][] in = new boolean[H][W];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) in[y][x] = !out[y][x];
        return in;
    }

    /** How much of each pixel is eye. [c] is left without eyes. */
    static double[][] eyes(double[][][] c) {
        boolean[][] hole = new boolean[H][W];
        for (int[] e : EYES) for (int y = e[1]; y < e[3]; y++) for (int x = e[0]; x < e[2]; x++) {
            if (c[y][x][0] < 175 || c[y][x][1] < 175) continue;
            if (!inFace(x, y)) continue;
            for (int dy = -12; dy <= 12; dy++) for (int dx = -12; dx <= 12; dx++) if (dx * dx + dy * dy <= 144) hole[y + dy][x + dx] = true;
        }
        double[][][] was = new double[H][W][];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) was[y][x] = c[y][x].clone();
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if (hole[y][x]) c[y][x] = new double[]{105, 100, 248};
        for (int round = 0; round < 6000; round++) for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
            if (!hole[y][x]) continue;
            for (int i = 0; i < 3; i++) c[y][x][i] = (c[y - 1][x][i] + c[y + 1][x][i] + c[y][x - 1][i] + c[y][x + 1][i]) / 4;
        }
        double[][] eye = new double[H][W];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if (hole[y][x]) {
            double a = ((was[y][x][0] - c[y][x][0]) / (254 - c[y][x][0]) + (was[y][x][1] - c[y][x][1]) / (254 - c[y][x][1])) / 2;
            eye[y][x] = a < 0.03 ? 0 : Math.min(1, a);
        }
        return eye;
    }

    static boolean inFace(int x, int y) {
        double dx = (x - 182) / 92.0, dy = (y - 246) / 74.0;
        return dx * dx + dy * dy < 1;
    }

    static BufferedImage body(double[][][] c, boolean[][] solid) {
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) out.setRGB(x, y, pixel(c[y][x], solid[y][x] ? 255 : top(c[y][x])));
        return out;
    }

    /** The colour that, this solid, looks like [p] over black. */
    static int pixel(double[] p, double alpha) {
        int a = (int) Math.round(Math.min(255, alpha));
        if (a < 2) return 0;
        int argb = a << 24;
        for (int i = 0; i < 3; i++) argb |= (int) Math.round(Math.min(255, p[i] * 255 / a)) << (16 - 8 * i);
        return argb;
    }

    /** The whole figure out of focus, a quarter as large, with room round it. */
    static BufferedImage glow(BufferedImage source) {
        int pad = 132, w = (W + pad * 2) / 4, h = (H + pad * 2) / 4;
        double[][][] small = new double[h][w][3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int i = 0; i < 16; i++) {
            int sx = X - pad + x * 4 + i % 4, sy = Y - pad + y * 4 + i / 4;
            if (sx < 0 || sy < 0 || sx >= source.getWidth() || sy >= source.getHeight()) continue;
            int p = source.getRGB(sx, sy);
            // Its colours, not its white: white light would only grey the dark behind it.
            double r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255, low = Math.min(r, Math.min(g, b)) * 0.82;
            small[y][x][0] += (r - low) / 16; small[y][x][1] += (g - low) / 16; small[y][x][2] += b / 16;
        }
        for (int round = 0; round < 3; round++) { small = blur(small, w, h, 9, true); small = blur(small, w, h, 9, false); }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setRGB(x, y, pixel(small[y][x], top(small[y][x])));
        return out;
    }

    static double[][][] blur(double[][][] in, int w, int h, int r, boolean across) {
        double[][][] out = new double[h][w][3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int d = -r; d <= r; d++) {
            int sx = across ? x + d : x, sy = across ? y : y + d;
            if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
            for (int i = 0; i < 3; i++) out[y][x][i] += in[sy][sx][i] / (2 * r + 1);
        }
        return out;
    }

    static void write(BufferedImage image, File file) throws Exception {
        ImageIO.write(image, "png", file);
        System.out.println(file.getName() + " " + image.getWidth() + "x" + image.getHeight() + " " + file.length() / 1024 + " KB");
    }
}
