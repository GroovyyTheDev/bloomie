package dev.bloomie.style;

import net.kyori.adventure.text.format.TextColor;

import java.util.List;

/**
 * A gradient through some colours. It fades in OKLab, a way to write colours in which equal steps look equal, so the middle
 * of a gradient does not turn grey or dark as it does when red, green and blue are mixed.
 */
final class Fade {

    /** Steps smaller than this cannot be told apart in two letters next to each other. */
    private static final double VISIBLE = 0.015;

    /** How much of the strength that is lost on the way comes back: 0 for nothing, 1 for everything. */
    private static final double VIVID = 0.6;

    private final double[][] stops;

    Fade(List<TextColor> colors) {
        stops = colors.stream().map(Fade::toLab).toArray(double[][]::new);
    }

    /** The place in OKLab of letter {@code index} of {@code length}. */
    double[] at(int index, int length) {
        if (stops.length == 1 || length <= 1) return stops[0];
        double position = (double) index / (length - 1) * (stops.length - 1);
        int from = Math.min((int) position, stops.length - 2);
        double part = position - from;
        double[] a = stops[from];
        double[] b = stops[from + 1];
        double green = a[1] + (b[1] - a[1]) * part;
        double blue = a[2] + (b[2] - a[2]) * part;
        // the straight way between two strong colours is paler than both of them, so this makes up for most of that
        double strength = Math.hypot(green, blue);
        double wanted = Math.hypot(a[1], a[2]) * (1 - part) + Math.hypot(b[1], b[2]) * part;
        double boost = strength < 1e-6 ? 1 : 1 + VIVID * (wanted / strength - 1);
        return new double[]{a[0] + (b[0] - a[0]) * part, green * boost, blue * boost};
    }

    static boolean looksSame(double[] a, double[] b) {
        return distance(a, b) < VISIBLE;
    }

    static double distance(double[] a, double[] b) {
        double l = a[0] - b[0];
        double m = a[1] - b[1];
        double n = a[2] - b[2];
        return Math.sqrt(l * l + m * m + n * n);
    }

    /** With the matrices from <a href="https://bottosson.github.io/posts/oklab/">the definition of OKLab</a>. */
    static double[] toLab(TextColor color) {
        double r = toLinear(color.red());
        double g = toLinear(color.green());
        double b = toLinear(color.blue());
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[]{
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    static TextColor toColor(double[] lab) {
        double l = cube(lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2]);
        double m = cube(lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2]);
        double s = cube(lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2]);
        return TextColor.color(
                fromLinear(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
                fromLinear(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
                fromLinear(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s));
    }

    private static double cube(double value) {
        return value * value * value;
    }

    private static double toLinear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static int fromLinear(double value) {
        double channel = value <= 0.0031308 ? value * 12.92 : 1.055 * Math.pow(value, 1 / 2.4) - 0.055;
        return (int) Math.round(Math.clamp(channel, 0, 1) * 255);
    }
}
