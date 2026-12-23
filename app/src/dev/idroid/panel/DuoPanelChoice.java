// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

/**
 * Which of an iPhone Duo's panels iOS is to show, chosen by the person rather than by the
 * foldable's hinge (DuoDisplay), apart from Android. Auto follows the screen in use, as before;
 * Outer and Inner hold one panel whatever the phone does, for a phone without a second screen
 * (a slab phone, or a desktop window such as Samsung DeX), where Auto always means the outer one.
 */
final class DuoPanelChoice {
    static final int AUTO = 0, OUTER = 1, INNER = 2;
    /** Kept in preferences by these names, not by number or by the words shown. */
    private static final String[] KEYS = {"auto", "outer", "inner"};

    /**
     * Which way up the device is held, as iOS is told it, chosen by hand: Auto follows the screen
     * (on a desktop monitor, which never turns, the outer panel is shown upright: PanelView),
     * Portrait and Landscape hold one. Kept by name.
     */
    static final int ROTATE_AUTO = 0, PORTRAIT = 1, LANDSCAPE = 2;
    private static final String[] TURN_KEYS = {"auto", "portrait", "landscape"};

    /** The screen's quarter turns held (PanelView): 0 portrait, 1 landscape; -1 for the window's own. */
    static int heldTurns(int orientation) {
        return orientation == PORTRAIT ? 0 : orientation == LANDSCAPE ? 1 : -1;
    }

    static int nextOrientation(int orientation) {
        return (validTurn(orientation) + 1) % TURN_KEYS.length;
    }

    /**
     * On a desktop display there is no Auto-rotate: a monitor does not turn, and a window's
     * shape is what its person made it, so it says nothing of how the device is held. The
     * device is held Portrait there until chosen otherwise.
     */
    static int desktopOrientation(int orientation) {
        return validTurn(orientation) == LANDSCAPE ? LANDSCAPE : PORTRAIT;
    }

    /**
     * On a desktop display there is no Auto panel either: there is no fold to follow there, so
     * a panel is always held, the outer one until the inner one is chosen.
     */
    static int desktopChoice(int choice) {
        return valid(choice) == INNER ? INNER : OUTER;
    }

    /** Outer and Inner in turn: a desktop display's (desktopChoice). */
    static int nextDesktop(int choice) {
        return desktopChoice(choice) == OUTER ? INNER : OUTER;
    }

    /** Portrait and Landscape in turn: a desktop display's (desktopOrientation). */
    static int nextDesktopOrientation(int orientation) {
        return desktopOrientation(orientation) == PORTRAIT ? LANDSCAPE : PORTRAIT;
    }

    /** The most of a monitor's height (and width) a window is made to take (window). */
    static final float MAX_FILL = 0.85f;

    /**
     * Where a desktop window at window ({left, top, right, bottom}, its caption `caption` high
     * above the picture) goes when the picture's shape changes to `aspect` (width over height):
     * a new panel or way up. turned: the device was turned, so the picture's width and height
     * swap first. The picture keeps its longer side, takes the new shape, is made to fit within
     * MAX_FILL of monitor ({left, top, right, bottom}), and keeps its top-left corner where that
     * stays on the monitor. Null where nothing is known to work it out from.
     */
    static int[] window(int[] window, int caption, float aspect, boolean turned, int[] monitor) {
        int pw = window[2] - window[0], ph = window[3] - window[1] - caption;
        int mw = monitor[2] - monitor[0], mh = monitor[3] - monitor[1];
        if (pw <= 0 || ph <= 0 || mw <= 0 || mh <= caption || !(aspect > 0f)) return null;
        int width = turned ? ph : pw, height = turned ? pw : ph;
        int longer = Math.max(width, height);
        if (aspect >= 1f) {
            width = longer;
            height = Math.max(1, Math.round(longer / aspect));
        } else {
            height = longer;
            width = Math.max(1, Math.round(longer * aspect));
        }
        float fit = Math.min(1f, Math.min(mw * MAX_FILL / width, (mh * MAX_FILL - caption) / height));
        width = Math.max(1, Math.round(width * fit));
        height = Math.max(1, Math.round(height * fit)) + caption;
        int left = Math.max(monitor[0], Math.min(window[0], monitor[2] - width));
        int top = Math.max(monitor[1], Math.min(window[1], monitor[3] - height));
        return new int[] {left, top, left + width, top + height};
    }

    static String orientationKey(int orientation) {
        return TURN_KEYS[validTurn(orientation)];
    }

    static int parseOrientation(String key) {
        for (int i = 0; i < TURN_KEYS.length; i++) if (TURN_KEYS[i].equals(key)) return i;
        return ROTATE_AUTO;
    }

    private static int validTurn(int orientation) {
        return orientation >= 0 && orientation < TURN_KEYS.length ? orientation : ROTATE_AUTO;
    }

    /** SpringBoard's hinge range: 0 shut (the outer panel), 180 flat (the inner one). */
    static final float SHUT = 0f, FLAT = 180f;

    private DuoPanelChoice() {}

    /** Whether iOS shows the inner panel: the choice where one is held, else the screen in use's. */
    static boolean showsInner(int choice, boolean unfoldedScreen) {
        if (choice == OUTER) return false;
        if (choice == INNER) return true;
        return unfoldedScreen;
    }

    /** The choice after `choice`, for one key or button that steps through them: Auto, Outer, Inner. */
    static int next(int choice) {
        return (valid(choice) + 1) % KEYS.length;
    }

    static String key(int choice) {
        return KEYS[valid(choice)];
    }

    /** The choice kept as `key`; Auto for anything else, a missing or older value included. */
    static int parse(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return AUTO;
    }

    private static int valid(int choice) {
        return choice >= 0 && choice < KEYS.length ? choice : AUTO;
    }

    /**
     * The hinge angles to tell iOS, one a step, as the hinge moves from `from` to `to` (whole
     * degrees), so that SpringBoard plays the Duo's fold transition rather than jumping between
     * panels. `steps` of at least 1; the last angle is `to`. The swap itself happens at 85
     * degrees (DuoHinge.SWAP), which every sweep from one end to the other passes.
     */
    static float[] sweep(float from, float to, int steps) {
        if (steps < 1) steps = 1;
        float[] angles = new float[steps];
        for (int i = 1; i <= steps; i++)
            angles[i - 1] = Math.round(from + (to - from) * i / steps);
        return angles;
    }
}
