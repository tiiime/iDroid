// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * An iPhone Duo's panel and orientation chosen by hand (DuoPanelChoice): Auto, Outer or Inner,
 * and Auto-rotate, Portrait or Landscape, for a window whose screen says nothing of a hinge or
 * of which way up it is held, such as a desktop window (Samsung DeX, Android's desktop
 * windowing) or split screen. Only made for the Duo (MainActivity). Both are kept apart for the
 * phone's own screen and for other displays (DuoDisplay), each taken up again on moving there.
 *
 * The choices are shown in a desktop window's caption bar where Android lets an app draw there
 * (Android 15's transparent caption, its system buttons' rectangles left free), and otherwise
 * behind a pull-down handle over the top of the panel, which keeps the whole height (a narrow
 * window, split screen, a desktop window filling its monitor). On the phone's own full screen they
 * are not shown, and the quick actions and Ctrl+Alt+D (panel) or Ctrl+Alt+R (orientation) choose
 * instead. On a desktop display there is no Auto-rotate (DuoPanelChoice.desktopOrientation). A
 * change of panel plays the Duo's fold transition by telling iOS the hinge moving from one end to
 * the other (sweep), as DuoHinge does with a real hinge; a desktop window is then opened again in
 * the panel's shape (reshape), as it is when it is turned.
 */
final class DuoControls {
    /** How the panel is told: the hinge angle, and whether iOS is to end on the inner panel. */
    interface Hinge { void tell(float degrees, boolean inner); }

    private static final int STEPS = 24, STEP_MS = 16;  // a sweep: about 0.4 s, at the Duo's own pace
    private static final long DROP_SHOWN_MS = 5000;     // pulled-down choices, unused, go again after

    private final MainActivity activity;
    private final View content;
    private final Hinge hinge;
    private final Runnable changed;
    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout bar;
    private LinearLayout choices;
    /**
     * Over the top of the panel where the caption has no room for the choices: a handle, and
     * below it the choices when pulled down (`pill`).
     */
    private final LinearLayout drop;
    private final FrameLayout pill;
    private boolean dropOpen;
    private final Runnable closeDrop = () -> setDropOpen(false);
    private int caption;           // the caption's height, from the last look at it
    /** The panel, and which way up: each one button showing the choice now, a click the next. */
    private android.widget.ImageView panelButton, turnButton;
    private static final int[] PANEL_LABELS = {R.string.duo_panel_auto, R.string.duo_panel_outer,
            R.string.duo_panel_inner};
    private static final int[] PANEL_ICONS = {R.drawable.nav_duo, R.drawable.nav_duo_outer,
            R.drawable.nav_duo_inner};
    private static final int[] TURN_ICONS = {R.drawable.nav_rotate_auto, R.drawable.nav_portrait,
            R.drawable.nav_landscape};
    private static final int[] TURN_LABELS = {R.string.duo_orientation_auto,
            R.string.duo_orientation_portrait, R.string.duo_orientation_landscape};
    private boolean turnKeyDown;   // Ctrl+Alt+R's down was taken, so its up is too
    private boolean desktop;       // the window is on a display not the phone's own (DuoDisplay)
    private boolean keyDown;       // Ctrl+Alt+D's down was taken, so its up is too
    private float[] sweep;         // the angles still to tell; null when none is under way
    private int sweepAt;
    private float sweepFrom;
    private boolean sweepInner;

    /**
     * `content` is the view the panel is in, moved down below the bar while it shows; `root` the
     * window's content frame holding it. `changed` runs on the main thread when the panel iOS
     * shows has changed: as a sweep passes SpringBoard's swap, and again when it ends.
     */
    DuoControls(MainActivity activity, FrameLayout root, View content, Hinge hinge, Runnable changed) {
        this.activity = activity;
        this.content = content;
        this.hinge = hinge;
        this.changed = changed;
        ui = new Ui(activity);
        bar = new FrameLayout(activity);
        bar.setVisibility(View.GONE);
        bar.setBackgroundColor(0xff000000);
        pill = new FrameLayout(activity);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0xEB0A0A0C);
        pillBg.setCornerRadius(ui.dp(18));
        pill.setBackground(pillBg);
        pill.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        pill.setVisibility(View.GONE);
        drop = new LinearLayout(activity);
        drop.setOrientation(LinearLayout.VERTICAL);
        drop.setGravity(Gravity.CENTER_HORIZONTAL);
        drop.setVisibility(View.GONE);
        drop.addView(handle(), new LinearLayout.LayoutParams(ui.dp(56), ui.dp(16)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.topMargin = ui.dp(4);
        drop.addView(pill, pl);
        buildChoices();
        bar.setOnApplyWindowInsetsListener((v, insets) -> {
            place(insets);
            return insets;
        });
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        root.addView(drop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        showChoice();
    }

    /**
     * The window has its content (after setContentView): the caption is asked for from the start,
     * as a desktop window (Samsung DeX) lays the app out below its caption, and reports none,
     * until the app says it draws there.
     */
    void attached() {
        drawCaption();
        desktop = DuoDisplay.onDesktop(activity);
        showChoice();
    }

    /**
     * The window may be on another display (a configuration change). Between the phone's own
     * screen and a desktop one (Samsung DeX), the choices kept for that one are taken up.
     */
    void displayChanged() {
        boolean now = DuoDisplay.onDesktop(activity);
        if (now == desktop) return;
        desktop = now;
        bar.requestApplyInsets();  // the handle stands over a desktop window filling its monitor too
        // A sweep under way was toward the other display's choice: the hinge is told this one's.
        main.removeCallbacks(step);
        sweep = null;
        showChoice();
        changed.run();
    }

    /**
     * The two buttons, sized for the display's density as it is now: built again when it changes,
     * as moving between the phone's screen and a desktop monitor does without a new activity.
     * As DesktopControls' are: an icon on a rounded track, the words in its tooltip.
     */
    private void buildChoices() {
        // Both in one row, which is what the caption's room is measured by and what is claimed
        // from its drag.
        if (choices != null && choices.getParent() != null) ((ViewGroup) choices.getParent()).removeView(choices);
        choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        panelButton = control(v -> nextPanel(false));
        turnButton = control(v -> orient(nextOrientationChoice(), false));
        // In the caption every press drags the window, unless the app claims the spot: desktop
        // windowing gives the app what falls in its system-gesture exclusion rects.
        if (Build.VERSION.SDK_INT >= 29)
            choices.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new Rect(0, 0, r - l, b - t))));
        bar.addView(choices, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(28), Gravity.START | Gravity.CENTER_VERTICAL));
    }

    /** One of the row's buttons. */
    private android.widget.ImageView control(View.OnClickListener click) {
        android.widget.ImageView b = new android.widget.ImageView(activity);
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        b.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        b.setColorFilter(ui.textPrimary);
        GradientDrawable track = new GradientDrawable();
        track.setColor(activity.getColor(R.color.quick_tile_top));
        track.setCornerRadius(ui.dp(14));
        b.setBackground(track);
        b.setOnClickListener(v -> {
            used();
            click.onClick(v);
        });
        b.setOnHoverListener((v, e) -> {
            used();
            return false;
        });
        b.setFocusable(false);  // a mouse's, not the keyboard's: no focus outline, typing stays iOS's
        if (Build.VERSION.SDK_INT >= 26) b.setDefaultFocusHighlightEnabled(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(36), ViewGroup.LayoutParams.MATCH_PARENT);
        if (choices.getChildCount() > 0) lp.leftMargin = ui.dp(8);
        choices.addView(b, lp);
        return b;
    }

    /**
     * The pull-down handle: a notch hanging from the top edge, as the Mac's key bar has
     * (MacControls). A click, or a pull down, shows the choices; a click hides them.
     */
    private View handle() {
        FrameLayout zone = new FrameLayout(activity);  // larger than the notch, to be easy to hit
        View notch = new View(activity);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000);
        float r = ui.dp(6);
        bg.setCornerRadii(new float[] {0, 0, 0, 0, r, r, r, r});
        notch.setBackground(bg);
        zone.addView(notch, new FrameLayout.LayoutParams(ui.dp(56), ui.dp(8), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        View grabber = new View(activity);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x66FFFFFF);
        g.setCornerRadius(ui.dp(1));
        grabber.setBackground(g);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(ui.dp(22), ui.dp(2),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gl.topMargin = ui.dp(3);
        zone.addView(grabber, gl);
        String says = activity.getString(R.string.duo_controls_handle);
        zone.setContentDescription(says);
        zone.setTooltipText(says);
        zone.setFocusable(false);
        zone.setOnTouchListener(new View.OnTouchListener() {
            private float downY;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!dropOpen && e.getRawY() - downY >= ui.dp(12)) setDropOpen(true);
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        if (Math.abs(e.getRawY() - downY) < ui.dp(12)) setDropOpen(!dropOpen);
                        return true;
                    default:
                        return true;
                }
            }
        });
        return zone;
    }

    /** The pulled-down choices shown or hidden; shown, they go again after a while unused. */
    private void setDropOpen(boolean open) {
        dropOpen = open;
        pill.setVisibility(open ? View.VISIBLE : View.GONE);
        pill.removeCallbacks(closeDrop);
        if (open) pill.postDelayed(closeDrop, DROP_SHOWN_MS);
    }

    /** A pulled-down choice was used: they stay a while longer. */
    private void used() {
        if (!dropOpen) return;
        pill.removeCallbacks(closeDrop);
        pill.postDelayed(closeDrop, DROP_SHOWN_MS);
    }

    /** The window's density changed (it moved display): the controls are sized afresh. */
    void densityChanged() {
        buildChoices();
        showChoice();
        bar.requestApplyInsets();
    }

    /**
     * Auto-rotate, Portrait, Landscape and round again, saying which: the keyboard. On a desktop
     * display Portrait and Landscape only.
     */
    void nextOrientation() {
        orient(nextOrientationChoice(), true);
    }

    private int nextOrientationChoice() {
        int now = DuoDisplay.orientation(activity);
        return desktop ? DuoPanelChoice.nextDesktopOrientation(now) : DuoPanelChoice.nextOrientation(now);
    }

    private void orient(int orientation, boolean say) {
        int before = DuoDisplay.heldTurns(activity);
        DuoDisplay.setOrientation(activity, orientation);
        showChoice();
        if (say) Toast.makeText(activity, activity.getString(R.string.duo_orientation_now,
                activity.getString(TURN_LABELS[orientation])), Toast.LENGTH_SHORT).show();
        changed.run();  // the picture turns, and iOS is told the device's turn anew
        if (DuoDisplay.heldTurns(activity) != before) reshape(true);
    }

    /**
     * A desktop window (not one filling its monitor) is opened again in the shape of the panel
     * shown, held the way chosen, so no part of it is left black beside iOS (DuoPanelChoice.window):
     * an app cannot resize its own window. turned: the device was turned, the window's sides swap.
     */
    private void reshape(boolean turned) {
        if (!desktop || !activity.isInMultiWindowMode() || Build.VERSION.SDK_INT < 30) return;
        Rect now = activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        Rect max = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
        if (now.equals(max)) return;  // full screen: the picture turns in place
        int[] panel = DuoDisplay.shown(activity);
        float aspect = (float) panel[0] / panel[1];
        if (DuoDisplay.heldTurns(activity) == 1) aspect = 1f / aspect;
        int[] to = DuoPanelChoice.window(new int[] {now.left, now.top, now.right, now.bottom}, caption,
                aspect, turned, new int[] {max.left, max.top, max.right, max.bottom});
        if (to == null) return;
        Rect bounds = new Rect(to[0], to[1], to[2], to[3]);
        if (bounds.equals(now)) return;
        stop();
        activity.openAgainAt(bounds);
    }

    /** Whether a sweep is telling the hinge: DuoHinge's angle waits until it ends. */
    boolean sweeping() {
        return sweep != null;
    }

    /** The window may have become or stopped being a desktop or split-screen one. */
    void windowChanged() {
        bar.requestApplyInsets();
    }

    /**
     * Auto, Outer, Inner and round again, saying which: quick actions and the keyboard. On a
     * desktop display Outer and Inner only.
     */
    void next() {
        nextPanel(true);
    }

    private void nextPanel(boolean say) {
        int now = DuoDisplay.choice(activity);
        choose(desktop ? DuoPanelChoice.nextDesktop(now) : DuoPanelChoice.next(now), say);
    }

    /** Ctrl+Alt+D steps the panel, Ctrl+Alt+R the orientation, before the key reaches iOS. */
    boolean key(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_R) {
            if (e.getAction() == KeyEvent.ACTION_UP && turnKeyDown) {
                turnKeyDown = false;
                return true;
            }
            if (e.getAction() != KeyEvent.ACTION_DOWN || !e.isCtrlPressed() || !e.isAltPressed()
                    || e.isMetaPressed() || e.isShiftPressed()) return false;
            turnKeyDown = true;
            if (e.getRepeatCount() == 0) nextOrientation();
            return true;
        }
        if (e.getKeyCode() != KeyEvent.KEYCODE_D) return false;
        if (e.getAction() == KeyEvent.ACTION_UP && keyDown) {
            keyDown = false;
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN || !e.isCtrlPressed() || !e.isAltPressed()
                || e.isMetaPressed() || e.isShiftPressed()) return false;
        keyDown = true;
        if (e.getRepeatCount() == 0) next();
        return true;
    }

    void stop() {
        main.removeCallbacks(step);
        pill.removeCallbacks(closeDrop);
        if (sweep != null) {
            sweep = null;
            changed.run();
        }
    }

    private void choose(int choice, boolean say) {
        boolean wasInner = DuoDisplay.showsInner(activity);
        DuoDisplay.setChoice(activity, choice);
        boolean inner = DuoDisplay.showsInner(activity);
        showChoice();
        if (say) {
            Toast.makeText(activity, activity.getString(R.string.duo_panel_now,
                    activity.getString(PANEL_LABELS[choice])), Toast.LENGTH_SHORT).show();
        }
        if (inner == wasInner && sweep == null) return;
        // From where the hinge was last told (mid-sweep: where that one had got to) to the other end.
        float from = sweep != null && sweepAt > 0 ? sweep[sweepAt - 1]
                : wasInner ? DuoPanelChoice.FLAT : DuoPanelChoice.SHUT;
        main.removeCallbacks(step);
        sweep = DuoPanelChoice.sweep(from, inner ? DuoPanelChoice.FLAT : DuoPanelChoice.SHUT, STEPS);
        sweepAt = 0;
        sweepFrom = from;
        sweepInner = inner;
        main.post(step);
    }

    private final Runnable step = new Runnable() {
        @Override
        public void run() {
            float[] s = sweep;
            if (s == null) return;
            float before = sweepAt > 0 ? s[sweepAt - 1] : sweepFrom;
            float d = s[sweepAt++];
            hinge.tell(d, sweepInner);
            // SpringBoard moves the picture to the other panel at 85 degrees (DuoHinge.SWAP).
            if ((before < 85f) != (d < 85f)) changed.run();
            if (sweepAt < s.length) {
                main.postDelayed(this, STEP_MS);
            } else {
                sweep = null;
                changed.run();
                reshape(false);  // after the fold has played: the window takes the new panel's shape
            }
        }
    };

    /** Each button shows the choice now, and says it and the next in its tooltip. */
    private void showChoice() {
        int panel = DuoDisplay.choice(activity);
        int nextPanel = desktop ? DuoPanelChoice.nextDesktop(panel) : DuoPanelChoice.next(panel);
        show(panelButton, PANEL_ICONS[panel], R.string.duo_panel_turn, PANEL_LABELS[panel], PANEL_LABELS[nextPanel]);
        int turn = DuoDisplay.orientation(activity);
        show(turnButton, TURN_ICONS[turn], R.string.duo_orientation_turn, TURN_LABELS[turn],
                TURN_LABELS[nextOrientationChoice()]);
    }

    private void show(android.widget.ImageView b, int icon, int says, int now, int next) {
        b.setImageResource(icon);
        String words = activity.getString(says, activity.getString(now), activity.getString(next));
        b.setContentDescription(words);
        b.setTooltipText(words);
    }

    /**
     * Shown in a desktop or split-screen window only. In the caption bar where Android 15 or later
     * gives one (desktop windowing; Samsung DeX from One UI 9) and there is room beside its
     * buttons, else behind a pull-down handle over the top of the panel (a narrow window, split
     * screen, a desktop window filling its monitor); the panel's view is moved down by the
     * caption only, so it keeps the rest of the height.
     */
    private void place(WindowInsets insets) {
        boolean windowed = activity.isInMultiWindowMode();
        int caption = Build.VERSION.SDK_INT >= 30 ? insets.getInsets(WindowInsets.Type.captionBar()).top : 0;
        this.caption = caption;
        boolean show = windowed || caption > 0 || desktop;
        int leading = -1;  // where the caption's leading buttons end; -1: not in the caption
        if (show && caption > 0 && Build.VERSION.SDK_INT >= 35) leading = captionRoom(insets);
        boolean inCaption = leading >= 0;
        boolean floating = show && !inCaption;
        ViewGroup into = floating ? pill : bar;
        if (choices.getParent() != into) {
            ((ViewGroup) choices.getParent()).removeView(choices);
            into.addView(choices, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ui.dp(28), floating ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL));
        }
        if (!floating && dropOpen) setDropOpen(false);
        drop.setVisibility(floating ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams dl = (FrameLayout.LayoutParams) drop.getLayoutParams();
        if (dl.topMargin != caption) {
            dl.topMargin = caption;
            drop.setLayoutParams(dl);
        }
        bar.setPadding(inCaption ? leading + ui.dp(LEADING_GAP_DP) : 0, 0, 0, 0);
        bar.setBackgroundColor(inCaption ? 0 : 0xff000000);  // the caption is drawn over either
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
        if (lp.height != caption) {
            lp.height = caption;
            bar.setLayoutParams(lp);
        }
        bar.setVisibility(caption > 0 ? View.VISIBLE : View.GONE);
        ViewGroup.MarginLayoutParams c = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
        if (c.topMargin != caption) {
            c.topMargin = caption;
            content.setLayoutParams(c);
        }
    }

    /** Between the caption's own button clusters, before our first control. */
    private static final int LEADING_GAP_DP = 8;
    /** Caption left free beside the choice, for dragging the window by it. */
    private static final int DRAG_ROOM_DP = 48;

    /**
     * Where the caption's leading buttons (DeX: the app's icon and its menu chevron) end, where
     * the choice fits between them and the trailing ones (minimise to close) with room left to
     * drag the window; -1 where it does not. The clusters are told by the edge they hug, not the
     * half they start in: in a narrow window the trailing one starts left of the middle.
     */
    @android.annotation.TargetApi(35)
    private int captionRoom(WindowInsets insets) {
        // The window's own width, as the caption's rects are given in: on a resize the insets come
        // before the views are laid out at the new size, so the root view's is still the old one's.
        int width = activity.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        if (width <= 0) return -1;
        int leading = 0, trailing = width;
        for (Rect r : insets.getBoundingRects(WindowInsets.Type.captionBar())) {
            if (r.left <= 0) leading = Math.max(leading, r.right);
            if (r.right >= width) trailing = Math.min(trailing, r.left);
        }
        choices.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int need = ui.dp(LEADING_GAP_DP) + choices.getMeasuredWidth() + ui.dp(DRAG_ROOM_DP);
        return trailing - leading >= need ? leading : -1;
    }

    /**
     * Android 15's transparent caption: the system leaves the bar's background to the app and
     * still draws its own buttons over it, and the empty stretch still drags the window.
     */
    private void drawCaption() {
        if (Build.VERSION.SDK_INT < 35) return;
        WindowInsetsController c = activity.getWindow().getInsetsController();
        if (c == null) return;
        int flag = WindowInsetsController.APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND;
        c.setSystemBarsAppearance(flag, flag);
    }
}
