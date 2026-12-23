// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

public final class DuoPanelChoiceTest {
    public static void main(String[] args) {
        // Auto follows the screen in use; a held choice does not.
        if (DuoPanelChoice.showsInner(DuoPanelChoice.AUTO, false)) throw new AssertionError("auto, folded");
        if (!DuoPanelChoice.showsInner(DuoPanelChoice.AUTO, true)) throw new AssertionError("auto, unfolded");
        if (DuoPanelChoice.showsInner(DuoPanelChoice.OUTER, true)) throw new AssertionError("outer, unfolded");
        if (!DuoPanelChoice.showsInner(DuoPanelChoice.INNER, false)) throw new AssertionError("inner, folded");

        // One key steps Auto, Outer, Inner and back; an unknown value starts again at Auto.
        if (DuoPanelChoice.next(DuoPanelChoice.AUTO) != DuoPanelChoice.OUTER) throw new AssertionError("auto next");
        if (DuoPanelChoice.next(DuoPanelChoice.OUTER) != DuoPanelChoice.INNER) throw new AssertionError("outer next");
        if (DuoPanelChoice.next(DuoPanelChoice.INNER) != DuoPanelChoice.AUTO) throw new AssertionError("inner next");
        if (DuoPanelChoice.next(7) != DuoPanelChoice.OUTER) throw new AssertionError("unknown next");

        // Kept by name, and anything else read as Auto.
        for (int c = 0; c < 3; c++)
            if (DuoPanelChoice.parse(DuoPanelChoice.key(c)) != c) throw new AssertionError("round trip " + c);
        if (DuoPanelChoice.parse(null) != DuoPanelChoice.AUTO) throw new AssertionError("missing");
        if (DuoPanelChoice.parse("Inner") != DuoPanelChoice.AUTO) throw new AssertionError("words, not keys");
        if (!"auto".equals(DuoPanelChoice.key(-1))) throw new AssertionError("negative key");

        // A sweep ends where it is going, passes SpringBoard's swap at 85, and moves one way.
        float[] open = DuoPanelChoice.sweep(DuoPanelChoice.SHUT, DuoPanelChoice.FLAT, 30);
        if (open.length != 30 || open[29] != 180f) throw new AssertionError("open end");
        boolean below = false, above = false;
        for (int i = 0; i < open.length; i++) {
            if (open[i] < 85f) below = true;
            if (open[i] > 85f) above = true;
            if (i > 0 && open[i] < open[i - 1]) throw new AssertionError("open goes back at " + i);
        }
        if (!below || !above) throw new AssertionError("open misses the swap");
        float[] shut = DuoPanelChoice.sweep(DuoPanelChoice.FLAT, DuoPanelChoice.SHUT, 30);
        if (shut[29] != 0f || shut[0] >= 180f) throw new AssertionError("shut");
        // Orientation: Auto leaves the window's turns; Portrait and Landscape hold one; kept by name.
        if (DuoPanelChoice.heldTurns(DuoPanelChoice.ROTATE_AUTO) != -1) throw new AssertionError("auto turns");
        if (DuoPanelChoice.heldTurns(DuoPanelChoice.PORTRAIT) != 0) throw new AssertionError("portrait turns");
        if (DuoPanelChoice.heldTurns(DuoPanelChoice.LANDSCAPE) != 1) throw new AssertionError("landscape turns");
        if (DuoPanelChoice.nextOrientation(DuoPanelChoice.LANDSCAPE) != DuoPanelChoice.ROTATE_AUTO)
            throw new AssertionError("landscape next");
        if (DuoPanelChoice.nextOrientation(DuoPanelChoice.ROTATE_AUTO) != DuoPanelChoice.PORTRAIT)
            throw new AssertionError("auto next");
        for (int o = 0; o < 3; o++)
            if (DuoPanelChoice.parseOrientation(DuoPanelChoice.orientationKey(o)) != o)
                throw new AssertionError("orientation round trip " + o);
        if (DuoPanelChoice.parseOrientation("outer") != DuoPanelChoice.ROTATE_AUTO) throw new AssertionError("panel key");

        // A desktop display has no Auto-rotate: Portrait until chosen, and the key steps two ways.
        if (DuoPanelChoice.desktopOrientation(DuoPanelChoice.ROTATE_AUTO) != DuoPanelChoice.PORTRAIT)
            throw new AssertionError("desktop auto");
        if (DuoPanelChoice.desktopOrientation(DuoPanelChoice.LANDSCAPE) != DuoPanelChoice.LANDSCAPE)
            throw new AssertionError("desktop landscape");
        if (DuoPanelChoice.nextDesktopOrientation(DuoPanelChoice.PORTRAIT) != DuoPanelChoice.LANDSCAPE
                || DuoPanelChoice.nextDesktopOrientation(DuoPanelChoice.LANDSCAPE) != DuoPanelChoice.PORTRAIT
                || DuoPanelChoice.nextDesktopOrientation(DuoPanelChoice.ROTATE_AUTO) != DuoPanelChoice.LANDSCAPE)
            throw new AssertionError("desktop next");

        // Nor an Auto panel: the outer one until the inner one is chosen, the key steps two ways.
        if (DuoPanelChoice.desktopChoice(DuoPanelChoice.AUTO) != DuoPanelChoice.OUTER
                || DuoPanelChoice.desktopChoice(DuoPanelChoice.INNER) != DuoPanelChoice.INNER
                || DuoPanelChoice.desktopChoice(9) != DuoPanelChoice.OUTER)
            throw new AssertionError("desktop choice");
        if (DuoPanelChoice.nextDesktop(DuoPanelChoice.OUTER) != DuoPanelChoice.INNER
                || DuoPanelChoice.nextDesktop(DuoPanelChoice.INNER) != DuoPanelChoice.OUTER
                || DuoPanelChoice.nextDesktop(DuoPanelChoice.AUTO) != DuoPanelChoice.INNER)
            throw new AssertionError("desktop next");

        // A desktop window takes the panel's shape, keeping the picture's longer side and its corner.
        float outer = 1398f / 2034f, inner = 2007f / 2853f;
        int[] monitor = {0, 0, 2560, 1440};
        int[] w = DuoPanelChoice.window(new int[] {100, 50, 600, 1050}, 40, outer, false, monitor);
        if (w[0] != 100 || w[1] != 50 || w[3] - w[1] - 40 != 960 || w[2] - w[0] != Math.round(960 * outer))
            throw new AssertionError("outer shape " + java.util.Arrays.toString(w));
        // To the inner panel: the longer side stays, the width follows its shape.
        int[] in = DuoPanelChoice.window(w, 40, inner, false, monitor);
        if (in[3] - in[1] != w[3] - w[1] || in[2] - in[0] != Math.round(960 * inner))
            throw new AssertionError("inner shape " + java.util.Arrays.toString(in));
        // Turned: the picture's sides swap, landscape in the panel's shape.
        int[] turned = DuoPanelChoice.window(w, 40, 1f / outer, true, monitor);
        if (turned[2] - turned[0] != 960 || turned[3] - turned[1] - 40 != Math.round(960 * outer))
            throw new AssertionError("turned " + java.util.Arrays.toString(turned));
        // Too tall for the monitor: fitted within 85% of its height, moved up onto it.
        int[] tall = DuoPanelChoice.window(new int[] {200, 600, 1800, 1400}, 40, outer, true, monitor);
        if (tall[3] - tall[1] > Math.round(1440 * DuoPanelChoice.MAX_FILL) + 1 || tall[1] < 0 || tall[3] > 1440
                || tall[0] != 200)
            throw new AssertionError("too tall " + java.util.Arrays.toString(tall));
        // Too wide for a narrow monitor: fitted within 85% of its width, moved left onto it.
        int[] wide = DuoPanelChoice.window(new int[] {500, 0, 1000, 1800}, 40, 1f / outer, true,
                new int[] {0, 0, 1080, 1920});
        if (wide[2] - wide[0] > Math.round(1080 * DuoPanelChoice.MAX_FILL) + 1 || wide[0] < 0 || wide[2] > 1080)
            throw new AssertionError("too wide " + java.util.Arrays.toString(wide));
        if (DuoPanelChoice.window(new int[] {0, 0, 0, 0}, 40, outer, false, monitor) != null)
            throw new AssertionError("empty window");

        float[] one = DuoPanelChoice.sweep(0f, 180f, 0);
        if (one.length != 1 || one[0] != 180f) throw new AssertionError("no steps");
    }
}
