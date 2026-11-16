import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dibuja el icono de Goal From Me en pixel art, estilo arcade de los 80: la pelota blanca y negra con el nombre del juego
 * (escudo azul arriba, "GOAL" y "FROM" en negro cruzando el centro y "ME" en rojo abajo) que sale disparada sobre
 * un atardecer retro en franjas, con estelas de velocidad y su sombra sobre el pasto.
 * Genera vectores de Android (cada pixel es un rectangulo), sin imagenes.
 *
 *     java tools/MakeIcon.java [--no-write] [vista_previa.png]
 *
 * Escribe en app/src/main/res/drawable/: ic_launcher_background.xml, ic_launcher_foreground.xml y ic_launcher_monochrome.xml
 * (para los iconos tematicos de Android 13+). Los vectores son generados: se cambian aca. Con --no-write solo dibuja la vista
 * previa (sirve para probar cambios sin tocar el proyecto).
 * Antes era un script de Python (make_icon.py); se paso a Java porque el JDK ya hace falta para compilar el juego.
 */
public class MakeIcon {
    static final int N = 54; // grilla de 54x54 pixeles; el icono de Android mide 108dp => 2dp por pixel (la zona segura son 33x33 al centro)

    // Cielo por bandas, de arriba a abajo: noche violeta -> magenta -> naranja -> amarillo.
    static final String[] SKY = {"#FF140B33", "#FF1D0F46", "#FF2A1158", "#FF3E1368", "#FF5A1473", "#FF7C1A78", "#FFA32673", "#FFCB3C66", "#FFEE5C55"};
    static final String[] SUN = {"#FFFFD35A", "#FFFFB547"}; // el sol: dos tonos
    static final String GRASS_A = "#FF1E7A3A", GRASS_B = "#FF176330"; // pasto a franjas
    static final String INK = "#FF0B0618";
    // La pelota: blanca con parches negros y un poco de sombra gris abajo a la derecha (con tramado, como en las consolas viejas).
    static final String WHITE_BALL = "#FFFFFFFF", BALL_SHADE = "#FFD3D6E0", BALL_SHADE_DEEP = "#FFA3A8BA";
    static final String PATCH = INK, PRINT = INK;
    static final String RED = "#FFE0262A"; // "ME"
    static final String NAVY = "#FF14286E", BLUE = "#FF2F62E0"; // el escudo
    static final String LIME = "#FFD9F24A";
    static final String STAR = "#FFFFF1B8";

    static final double CX = 27.0, CY = 26.0, R = 16.0; // la pelota
    static final int GROUND = 42; // fila donde empieza el pasto

    // Letras de 3x5 (la N lleva 4 de ancho para que se lea).
    static final Map<Character, String[]> FONT = new LinkedHashMap<>();
    static {
        FONT.put('G', new String[]{"XXX", "X..", "X.X", "X.X", "XXX"});
        FONT.put('O', new String[]{"XXX", "X.X", "X.X", "X.X", "XXX"});
        FONT.put('A', new String[]{".X.", "X.X", "XXX", "X.X", "X.X"});
        FONT.put('L', new String[]{"X..", "X..", "X..", "X..", "XXX"});
        FONT.put('F', new String[]{"XXX", "X..", "XX.", "X..", "X.."});
        FONT.put('R', new String[]{"XXX.", "X..X", "XXX.", "X.X.", "X..X"}); // 4 de ancho para que no se confunda con la A
        FONT.put('M', new String[]{"X...X", "XX.XX", "X.X.X", "X...X", "X...X"}); // 5 de ancho: con 3 no se lee
        FONT.put('E', new String[]{"XXX", "X..", "XX.", "X..", "XXX"});
    }
    static final int[] SLANT = {0, 0, 0, 0, 0}; // corrimiento de cada fila (cursiva); con letras de 3x5 se vuelve ilegible, asi que va derecha
    // Tres renglones: GOAL y FROM en el centro de la pelota, ME (en rojo) abajo; el escudo arriba de todo.
    static final int TEXT_Y = (int) Math.round(CY) - 6;
    static final int FROM_Y = TEXT_Y + 6;
    static final int ME_Y = FROM_Y + 8;
    static final int CREST_Y = TEXT_Y - 8;

    /** Parches negros: centro (dx, dy desde el centro de la pelota), medio ancho, medio alto. Los de los bordes quedan cortados por la pelota. */
    static final double[][] PATCHES = {
        {-10.4, -9.8, 6.4, 5.4}, {10.4, -9.8, 6.4, 5.4},   // arriba, a los lados del escudo
        {-12.0, 11.0, 5.8, 5.2}, {12.0, 11.0, 5.8, 5.2},   // abajo, a los lados de ME
        {0.0, 17.5, 6.0, 6.5},                             // abajo del todo
    };

    static long key(int x, int y) { return ((long) x << 32) | (y & 0xffffffffL); }
    static int kx(long k) { return (int) (k >> 32); }
    static int ky(long k) { return (int) k; }

    /** Dibuja una palabra con la fuente de 3x5: {(x, y): color}. [slant]: corrimiento de cada fila (cursiva); null = derecha. */
    static void word(Map<Long, String> out, String word, int cx, int y0, int[] slant, String color) {
        int w = word.length() - 1;
        for (char ch : word.toCharArray()) w += FONT.get(ch)[0].length();
        int x = (int) Math.round(cx - w / 2.0 - (slant == null ? 0 : 0.5));
        for (char ch : word.toCharArray()) {
            String[] g = FONT.get(ch);
            for (int r = 0; r < g.length; r++)
                for (int c = 0; c < g[r].length(); c++)
                    if (g[r].charAt(c) == 'X') out.put(key(x + c + (slant == null ? 0 : slant[r]), y0 + r), color);
            x += g[0].length() + 1;
        }
    }

    /** Lo estampado en la pelota: el nombre del juego, el escudo y una rayita roja sobre "ME". */
    static Map<Long, String> marks() {
        Map<Long, String> out = new LinkedHashMap<>();
        word(out, "GOAL", (int) CX, TEXT_Y, SLANT, PRINT);
        word(out, "FROM", (int) CX, FROM_Y, SLANT, PRINT);
        word(out, "ME", (int) CX, ME_Y, null, RED);
        // Una rayita roja punteada entre FROM y ME (simetrica respecto del centro).
        for (int x : new int[]{22, 24, 26, 28, 30, 32}) out.put(key(x, ME_Y - 2), RED);
        // Escudo de 6x7 con un emblema blanco de 2x2.
        String[] crest = {"NNNNNN", "NBBBBN", "NBWWBN", "NBWWBN", "NBBBBN", ".NBBN.", "..NN.."};
        for (int r = 0; r < crest.length; r++)
            for (int c = 0; c < 6; c++) {
                char ch = crest[r].charAt(c);
                if (ch == '.') continue;
                out.put(key((int) CX - 3 + c, CREST_Y + r), ch == 'N' ? NAVY : ch == 'B' ? BLUE : WHITE_BALL);
            }
        return out;
    }

    /** Que tan adentro de un parche cae el punto: 1 o menos = adentro. Es un rombo con las puntas redondeadas. */
    static double patchNorm(double[] p, double dx, double dy) {
        double a = Math.abs(dx - p[0]) / p[2], b = Math.abs(dy - p[1]) / p[3];
        return Math.pow(Math.pow(a, 1.5) + Math.pow(b, 1.5), 1 / 1.5);
    }

    /** true si el pixel (x, y) o alguno de sus 8 vecinos esta estampado. */
    static boolean nearMark(Map<Long, String> marks, int x, int y) {
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) if (marks.containsKey(key(x + i, y + j))) return true;
        return false;
    }

    /** {(x, y): color} de la pelota: contorno de tinta, blanco con sombra abajo a la derecha, parches negros y lo estampado. */
    static Map<Long, String> ball() {
        Map<Long, String> px = new LinkedHashMap<>();
        Map<Long, String> marks = marks();
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                double dx = x + .5 - CX, dy = y + .5 - CY;
                double d = Math.hypot(dx, dy);
                if (d > R) continue;
                String col = WHITE_BALL;
                boolean odd = ((x + y) & 1) == 1;
                // Sombra en dos tonos, finita y abajo a la derecha; en el borde de cada tono, un tramado de damero.
                double s = dx + dy;
                if ((s > 9.0 && d > R - 4.2) || (s > 7.0 && d > R - 5.0 && !odd)) col = BALL_SHADE;
                if ((s > 16.0 && d > R - 2.6) || (s > 14.0 && d > R - 3.4 && !odd)) col = BALL_SHADE_DEEP;
                // Ningun parche se le acerca a lo estampado a menos de un pixel.
                if (!nearMark(marks, x, y)) {
                    for (double[] p : PATCHES) if (patchNorm(p, dx, dy) <= 1.0) col = PATCH;
                }
                if (d > R - 1.2) col = INK;
                px.put(key(x, y), col);
            }
        }
        for (Map.Entry<Long, String> e : marks.entrySet()) {
            String cur = px.get(e.getKey());
            if (cur != null && !cur.equals(INK)) px.put(e.getKey(), e.getValue());
        }
        return px;
    }

    static final int[][] TRAILS = {{20, 4, 10}, {24, 1, 10}, {28, 5, 10}, {32, 8, 11}}; // {fila, x0, x1}; cada estela mide 2 de alto

    static String[][] spriteGrid() {
        String[][] g = new String[N][N];
        // Sombra eliptica sobre el pasto, en el piso.
        for (int y = GROUND; y < N; y++)
            for (int x = 0; x < N; x++)
                if (Math.pow((x + .5 - CX) / 10.5, 2) + Math.pow((y + .5 - (GROUND + 3.0)) / 2.6, 2) <= 1) g[y][x] = "#8C000000";
        // Estelas de velocidad hacia la izquierda (la pelota viene de abajo a la izquierda).
        for (int[] t : TRAILS) for (int x = t[1]; x <= t[2]; x++) { g[t[0]][x] = LIME; g[t[0] + 1][x] = LIME; }
        // Pelota (con una sombra dura de un pixel abajo a la derecha para que se despegue del cielo).
        Map<Long, String> b = ball();
        for (long k : b.keySet()) {
            int x = kx(k), y = ky(k);
            if (x + 1 < N && y + 1 < N && !b.containsKey(key(x + 1, y + 1)) && g[y + 1][x + 1] == null) g[y + 1][x + 1] = "#66000000";
        }
        for (Map.Entry<Long, String> e : b.entrySet()) g[ky(e.getKey())][kx(e.getKey())] = e.getValue();
        // Destellos (cruces de un pixel) y estrellitas.
        int[][] sparks = {{44, 9}, {9, 12}};
        int[][] cross = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] s : sparks) for (int[] c : cross) g[s[1] + c[1]][s[0] + c[0]] = (c[0] == 0 && c[1] == 0) ? "#FFFFFFFF" : STAR;
        g[16][46] = STAR;
        g[36][6] = STAR;
        return g;
    }

    static String[][] backgroundGrid() {
        String[][] g = new String[N][N];
        for (int y = 0; y < N; y++) {
            int band = Math.min(y * SKY.length / GROUND, SKY.length - 1);
            for (int x = 0; x < N; x++) g[y][x] = SKY[band];
        }
        // Sol retro: disco con las franjas que lo van cortando hacia abajo (cada vez mas anchas), detras de la pelota.
        int scx = 27, scy = 28;
        double sr = 21.7;
        java.util.Set<Integer> cuts = new java.util.HashSet<>(java.util.Arrays.asList(31, 34, 37, 38, 40, 41));
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                if (Math.hypot(x + .5 - scx, y + .5 - scy) <= sr && y < GROUND) {
                    if (cuts.contains(y)) continue; // cortes del sol
                    g[y][x] = y < 28 ? SUN[0] : SUN[1];
                }
            }
        }
        // Pasto a franjas verticales.
        for (int y = GROUND; y < N; y++)
            for (int x = 0; x < N; x++) g[y][x] = ((x / 6) % 2 == 0) ? GRASS_A : GRASS_B;
        for (int x = 0; x < N; x++) g[GROUND][x] = "#FF35A04E"; // borde iluminado del cesped
        // Estrellas fijas en el cielo.
        int[][] stars = {{4, 3}, {16, 6}, {33, 2}, {46, 4}, {39, 13}, {8, 21}};
        for (int[] s : stars) g[s[1]][s[0]] = "#FFE9DEFF";
        return g;
    }

    /** Silueta de un solo color: contorno, parches y estampado de la pelota (el blanco queda calado), mas las estelas y la sombra. */
    static String[][] monochromeGrid() {
        String[][] m = new String[N][N];
        for (Map.Entry<Long, String> e : ball().entrySet()) {
            String c = e.getValue();
            if (c.equals(INK) || c.equals(PATCH) || c.equals(PRINT) || c.equals(RED) || c.equals(NAVY) || c.equals(BLUE))
                m[ky(e.getKey())][kx(e.getKey())] = "#FF000000";
        }
        for (int[] t : TRAILS) for (int x = t[1]; x <= t[2]; x++) { m[t[0]][x] = "#FF000000"; m[t[0] + 1][x] = "#FF000000"; }
        for (int x = 15; x < 39; x++) { m[GROUND + 2][x] = "#FF000000"; m[GROUND + 3][x] = "#FF000000"; }
        return m;
    }

    static String vector(String[][] grid) {
        Map<String, List<int[]>> runs = new LinkedHashMap<>();
        for (int y = 0; y < N; y++) {
            int x = 0;
            while (x < N) {
                String c = grid[y][x];
                if (c == null) { x++; continue; }
                int x2 = x;
                while (x2 + 1 < N && c.equals(grid[y][x2 + 1])) x2++;
                runs.computeIfAbsent(c, k -> new ArrayList<>()).add(new int[]{x, y, x2 - x + 1});
                x = x2 + 1;
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        sb.append("<!-- Generado por tools/MakeIcon.java: no editar a mano. -->\n");
        sb.append("<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n");
        sb.append("    android:width=\"108dp\" android:height=\"108dp\"\n");
        sb.append("    android:viewportWidth=\"").append(N).append("\" android:viewportHeight=\"").append(N).append("\">\n");
        for (Map.Entry<String, List<int[]>> e : runs.entrySet()) {
            StringBuilder d = new StringBuilder();
            for (int[] r : e.getValue()) {
                if (d.length() > 0) d.append(' ');
                d.append('M').append(r[0]).append(',').append(r[1]).append('h').append(r[2]).append("v1h-").append(r[2]).append('z');
            }
            sb.append("    <path android:fillColor=\"").append(e.getKey()).append("\" android:pathData=\"").append(d).append("\" />\n");
        }
        sb.append("</vector>\n");
        return sb.toString();
    }

    static int[] rgba(String h) {
        int[] v = new int[4];
        for (int i = 0; i < 4; i++) v[i] = Integer.parseInt(h.substring(1 + 2 * i, 3 + 2 * i), 16);
        return new int[]{v[1], v[2], v[3], v[0]};
    }

    /** Pinta el icono (fondo + frente) en [img] desde (ox, oy), con [scale] pixeles por pixel; con [circle] lo recorta con la mascara redonda del launcher. */
    static void paint(BufferedImage img, int ox, int oy, int scale, boolean circle) {
        String[][] bg = backgroundGrid(), fg = spriteGrid();
        int size = N * scale;
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int[] c = rgba(bg[y][x]);
                if (fg[y][x] != null) {
                    int[] f = rgba(fg[y][x]);
                    double a = f[3] / 255.0;
                    for (int i = 0; i < 3; i++) c[i] = (int) (c[i] * (1 - a) + f[i] * a);
                }
                int argb = 0xFF000000 | (c[0] << 16) | (c[1] << 8) | c[2];
                for (int dy = 0; dy < scale; dy++)
                    for (int dx = 0; dx < scale; dx++) {
                        int px = x * scale + dx, py = y * scale + dy;
                        // La zona visible con mascara redonda son 72 de los 108dp: 2/3 del lado.
                        if (circle && Math.hypot(px + .5 - size / 2.0, py + .5 - size / 2.0) > size / 3.0) continue;
                        img.setRGB(ox + px, oy + py, argb);
                    }
            }
        }
    }

    /** Vista previa: el icono completo a lo grande, recortado con la mascara circular del launcher y, a la derecha, en tamano de launcher. */
    static void preview(File out) throws IOException {
        int big = 12, small = 3;
        int size = N * big;
        int w = size * 2 + 16 + 16 + N * small;
        BufferedImage img = new BufferedImage(w, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, 0xFF303030);
        paint(img, 0, 0, big, false);
        paint(img, size + 16, 0, big, true);
        paint(img, size * 2 + 32, 0, small, true);
        javax.imageio.ImageIO.write(img, "png", out);
    }

    static void write(File f, String text) throws IOException {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    public static void main(String[] args) throws IOException {
        boolean noWrite = false;
        String previewPath = null;
        for (String a : args) {
            if (a.equals("--no-write")) noWrite = true;
            else previewPath = a;
        }
        if (!noWrite) {
            File d = new File("app/src/main/res/drawable");
            if (!d.isDirectory()) throw new IOException("correlo desde la raiz del proyecto: " + d.getAbsolutePath());
            write(new File(d, "ic_launcher_background.xml"), vector(backgroundGrid()));
            write(new File(d, "ic_launcher_foreground.xml"), vector(spriteGrid()));
            write(new File(d, "ic_launcher_monochrome.xml"), vector(monochromeGrid()));
            System.out.println("icono escrito en " + d.getPath());
        }
        if (previewPath != null) {
            preview(new File(previewPath));
            System.out.println("vista previa: " + previewPath);
        }
    }
}
