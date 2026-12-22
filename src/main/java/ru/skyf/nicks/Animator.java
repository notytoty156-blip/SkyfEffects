package ru.skyf.nicks;

import java.util.Random;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/** Строит один кадр анимации ника. */
public final class Animator {

    public enum Type { GLITCH, SHIMMER, STRIPES, TWITCH, PULSE, WAVE, FLAME }

    private static final String NOISE = "#%&@$*/|?!<>=+~▒░";

    private Animator() {}

    public static Component frame(String name, Type type, int[] c, int step) {
        TextComponent.Builder out = Component.text();
        Random random = new Random(step * 7919L + name.hashCode());
        int n = name.length();
        for (int i = 0; i < n; i++) {
            char ch = name.charAt(i);
            Style.Builder style = Style.style();
            int color = c[0];
            switch (type) {
                case GLITCH -> {
                    boolean burst = step % 40 < 2;
                    double roll = random.nextDouble();
                    if (burst) {
                        color = c[(i + step) % c.length];
                        style.apply(shadow(c[Math.min(1, c.length - 1)], 200));
                    } else if (roll < 0.06) {
                        ch = NOISE.charAt(random.nextInt(NOISE.length()));
                        color = c[Math.min(1, c.length - 1)];
                    } else if (roll < 0.14) {
                        color = c[Math.min(2, c.length - 1)];
                        style.apply(shadow(c[Math.min(1, c.length - 1)], 230));
                    }
                    out.append(Component.text(String.valueOf(ch), style.color(TextColor.color(color)).build()));
                    if (!burst && random.nextDouble() < 0.025) { // «заикание»: буква продублирована
                        out.append(Component.text(String.valueOf(ch),
                                Style.style(TextColor.color(c[Math.min(1, c.length - 1)]))));
                    }
                    continue;
                }
                case SHIMMER -> {
                    double pos = (step * 0.7) % (n + 8) - 4;
                    double k = Math.max(0, 1 - Math.abs(i - pos) / 3.0);
                    color = lerp(c[0], c[Math.min(1, c.length - 1)], k);
                    if (k > 0.05) style.apply(shadow(c[Math.min(2, c.length - 1)], (int) (255 * k)));
                    if (k > 0.75) style.decoration(TextDecoration.BOLD, true);
                }
                case STRIPES -> {
                    int phase = Math.floorMod(i - step / 2, 4);
                    color = phase < 2 ? c[0] : c[Math.min(1, c.length - 1)];
                }
                case TWITCH -> {
                    boolean burst = step % 25 == 0;
                    double roll = random.nextDouble();
                    if (burst) {
                        color = c[Math.min(2, c.length - 1)];
                        style.decoration(i % 2 == 0 ? TextDecoration.ITALIC : TextDecoration.BOLD, true);
                    } else if (roll < 0.02) {
                        style.decoration(TextDecoration.OBFUSCATED, true);
                    } else if (roll < 0.12) {
                        color = c[Math.min(1, c.length - 1)];
                        style.decoration(random.nextBoolean() ? TextDecoration.BOLD : TextDecoration.ITALIC, true);
                        style.apply(shadow(c[Math.min(1, c.length - 1)], 160));
                    }
                }
                case PULSE -> {
                    double k = (Math.sin(step * 0.22 + i * 0.35) + 1) / 2;
                    color = lerp(c[0], c[Math.min(1, c.length - 1)], k);
                    if (k > 0.88) style.decoration(TextDecoration.BOLD, true);
                }
                case WAVE -> color = sample(c, ((double) i / Math.max(1, n) + step * 0.04) % 1.0, true);
                case FLAME -> {
                    double v = random.nextDouble() * 0.6 + 0.4 * (Math.sin(step * 0.3 + i) + 1) / 2;
                    color = sample(c, v, false);
                    if (v > 0.82) style.decoration(TextDecoration.BOLD, true);
                }
            }
            out.append(Component.text(String.valueOf(ch), style.color(TextColor.color(color)).build()));
        }
        return out.build();
    }

    private static ShadowColor shadow(int rgb, int alpha) {
        return ShadowColor.shadowColor((Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF));
    }

    private static int lerp(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) (((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) (((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) ((a & 255) * (1 - k) + (b & 255) * k);
        return (r << 16) | (g << 8) | bl;
    }

    /** Цвет на палитре; cyclic - палитра замыкается в кольцо. */
    private static int sample(int[] c, double t, boolean cyclic) {
        if (c.length == 1) return c[0];
        int segments = cyclic ? c.length : c.length - 1;
        double scaled = Math.max(0, Math.min(0.9999, t)) * segments;
        int index = (int) scaled;
        return lerp(c[index], c[(index + 1) % c.length], scaled - index);
    }
}
