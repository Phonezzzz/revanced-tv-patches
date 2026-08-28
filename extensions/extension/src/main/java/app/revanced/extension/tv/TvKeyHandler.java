package app.revanced.extension.tv;

import android.app.Activity;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point for Android TV D-pad navigation.
 *
 * <p>The ReVanced patch injects a call to {@link #handleKeyEvent(Activity, KeyEvent)} at the top of
 * YouTube's {@code MainActivity.dispatchKeyEvent}. The handler returns {@code true} for D-pad keys
 * that it consumed, which prevents YouTube's touch-oriented key handler from treating them as page
 * scroll keys. All other keys (including BACK, volume and media keys) return {@code false} and keep
 * the original behaviour.
 *
 * <p>Navigation is built from the actual actionable views in the current window rather than raw
 * focusable containers. Directional moves use a bounded geometric search over those confirmed
 * targets, and player controls are treated as their native YouTube control views.
 */
public final class TvKeyHandler {
    private static final String TAG = "TvKeyHandler";

    private TvKeyHandler() {
    }

    private static WeakReference<View> focusedView;
    private static WeakReference<FocusIndicatorOverlay> overlay;
    private static WeakReference<ViewGroup> overlayParent;
    private static int lastHandledKeyCode = KeyEvent.KEYCODE_UNKNOWN;
    private static boolean lastHandledResult;

    public static boolean handleKeyEvent(Activity activity, KeyEvent event) {
        if (activity == null || event == null) {
            return false;
        }

        final int keyCode = event.getKeyCode();
        if (!isDirectionalKey(keyCode) && !isActivationKey(keyCode)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0
                && keyCode == KeyEvent.KEYCODE_BACK) {
                clearFocus();
            }
            return false;
        }

        debug(
            "handleKeyEvent action=" + event.getAction()
                + " repeat=" + event.getRepeatCount()
                + " keyCode=" + keyCode
        );

        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            lastHandledKeyCode = keyCode;
            lastHandledResult = isActivationKey(keyCode)
                ? activate(activity)
                : moveFocus(activity, keyCodeToDirection(keyCode));
        }

        return keyCode == lastHandledKeyCode && lastHandledResult;
    }

    private static void debug(String message) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, message);
        }
    }

    private static boolean isDirectionalKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return false;
        }
    }

    private static boolean isActivationKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return true;
            default:
                return false;
        }
    }

    private static int keyCodeToDirection(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            default:
                return View.FOCUS_RIGHT;
        }
    }

    private static boolean moveFocus(Activity activity, int direction) {
        final ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        final FocusIndicatorOverlay indicator = installOverlay(root);
        if (isPlayerScreen(root)) {
            MediaSessionChannelAdjuster.ensure(activity);
        }

        View current = focusedView == null ? null : focusedView.get();
        if (current == null || !current.isShown()) {
            current = root.findFocus();
        }
        debug(
            "moveFocus direction=" + describeDirection(direction)
                + " current=" + describe(current)
        );

        final List<View> candidates;
        if (isPlayerScreen(root)) {
            final View controlsOverlay = findViewByEntryName(root, "youtube_controls_overlay");
            candidates = controlsOverlay != null
                ? collectActionableTargets(controlsOverlay)
                : collectActionableTargets(root);
        } else {
            candidates = collectActionableTargets(root);
        }
        debug("moveFocus candidateCount=" + candidates.size());

        if (candidates.isEmpty()) {
            debug("moveFocus no actionable targets");
            clearFocus();
            return false;
        }

        if (current != null
            && !isActionable(current)
            && !isPlayerScreen(root)
            && !isPlayerContainer(current)) {
            debug("moveFocus native fallback current=" + describe(current));
            clearFocus();
            return false;
        }

        View next;
        if (current == null || !isActionable(current)) {
            next = chooseInitialTarget(candidates, root, current);
            debug("moveFocus initial fallback nearest=" + describe(next));
        } else {
            next = geometricSearch(candidates, current, direction);
        }

        if (next == null) {
            debug("moveFocus no next target");
            clearFocus();
            return false;
        }

        next.requestFocus();
        focusedView = new WeakReference<>(next);
        indicator.showFor(next);
        indicator.bringToFront();
        debug("moveFocus selected next=" + describe(next));
        return true;
    }

    private static boolean activate(Activity activity) {
        final ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        if (isPlayerScreen(root)) {
            MediaSessionChannelAdjuster.ensure(activity);
        }

        if (isPlayerControlsHidden(root)) {
            debug("activate player controls hidden, toggling native controls");
            View toggleTarget = findViewByEntryName(root, "player_overlays");
            if (toggleTarget == null) {
                toggleTarget = findViewByEntryName(root, "youtube_controls_overlay");
            }
            if (toggleTarget == null) {
                toggleTarget = findViewByEntryName(root, "player_view");
            }
            synthesizeTap(toggleTarget != null ? toggleTarget : root);
            return true;
        }

        final List<View> candidates;
        if (isPlayerScreen(root)) {
            final View controlsOverlay = findViewByEntryName(root, "youtube_controls_overlay");
            candidates = controlsOverlay != null
                ? collectActionableTargets(controlsOverlay)
                : collectActionableTargets(root);
        } else {
            candidates = collectActionableTargets(root);
        }

        View current = focusedView == null ? null : focusedView.get();
        if (current == null || !current.isShown()) {
            current = root.findFocus();
        }

        if (candidates.isEmpty()) {
            debug("activate no actionable targets");
            clearFocus();
            return false;
        }

        if (current == null || !isActionable(current)) {
            current = chooseInitialTarget(candidates, root, current);
            debug("activate initial target=" + describe(current));
        }

        debug("activate current=" + describe(current));

        if (current.performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_CLICK, null)) {
            debug("activate used accessibility ACTION_CLICK");
            return true;
        }

        if (current.performClick()) {
            debug("activate used performClick");
            return true;
        }

        debug("activate native click failed, falling back to synthetic tap");
        synthesizeTap(current);
        return true;
    }

    private static View geometricSearch(List<View> candidates, View current, int direction) {
        final int[] currentLocation = new int[2];
        current.getLocationInWindow(currentLocation);

        final float currentX = currentLocation[0] + current.getWidth() / 2f;
        final float currentY = currentLocation[1] + current.getHeight() / 2f;
        final int currentLeft = currentLocation[0];
        final int currentTop = currentLocation[1];
        final int currentRight = currentLocation[0] + current.getWidth();
        final int currentBottom = currentLocation[1] + current.getHeight();

        View best = null;
        float bestScore = Float.MAX_VALUE;

        for (View candidate : candidates) {
            if (candidate == current) {
                continue;
            }

            final int[] candidateLocation = new int[2];
            candidate.getLocationInWindow(candidateLocation);

            final float candidateX = candidateLocation[0] + candidate.getWidth() / 2f;
            final float candidateY = candidateLocation[1] + candidate.getHeight() / 2f;

            final float dx = candidateX - currentX;
            final float dy = candidateY - currentY;

            final boolean horizontal = isHorizontal(direction);
            final float primaryDelta = horizontal
                ? (direction == View.FOCUS_LEFT ? -dx : dx)
                : (direction == View.FOCUS_UP ? -dy : dy);

            if (primaryDelta <= 1f) {
                debug(
                    "geometricSearch exclude " + describe(candidate)
                        + " reason=not-in-direction dx=" + dx + " dy=" + dy
                );
                continue;
            }

            final int candidateLeft = candidateLocation[0];
            final int candidateTop = candidateLocation[1];
            final int candidateRight = candidateLocation[0] + candidate.getWidth();
            final int candidateBottom = candidateLocation[1] + candidate.getHeight();

            final float gap = horizontal
                ? verticalGap(currentTop, currentBottom, candidateTop, candidateBottom)
                : horizontalGap(currentLeft, currentRight, candidateLeft, candidateRight);

            // Prefer the nearest item, penalise strong perpendicular displacement, and mildly
            // favour larger targets so nested action buttons do not beat their parent card.
            final float area = candidate.getWidth() * candidate.getHeight();
            final float areaPenalty = 1_000_000f / (area + 1_000f);
            final float score = primaryDelta + gap * 2.0f + areaPenalty;

            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }

        if (best != null) {
            debug(
                "geometricSearch best=" + describe(best)
                    + " score=" + bestScore
            );
        }

        return best;
    }

    private static float verticalGap(int topA, int bottomA, int topB, int bottomB) {
        if (bottomA <= topB) {
            return topB - bottomA;
        }
        if (bottomB <= topA) {
            return topA - bottomB;
        }
        return 0f;
    }

    private static float horizontalGap(int leftA, int rightA, int leftB, int rightB) {
        if (rightA <= leftB) {
            return leftB - rightA;
        }
        if (rightB <= leftA) {
            return leftA - rightB;
        }
        return 0f;
    }

    private static boolean isHorizontal(int direction) {
        return direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT;
    }

    private static List<View> collectActionableTargets(View root) {
        final List<View> all = new ArrayList<>();
        collectActionableTargets(root, all);

        final List<View> primary = new ArrayList<>();
        for (View candidate : all) {
            if (!hasLargerActionableAncestor(candidate, all)) {
                primary.add(candidate);
            }
        }
        return primary;
    }

    private static void collectActionableTargets(View view, List<View> out) {
        if (view == null || !view.isShown()) {
            return;
        }

        if (view != currentOverlay() && isActionable(view)) {
            out.add(view);
        }

        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectActionableTargets(group.getChildAt(i), out);
            }
        }
    }

    private static boolean isActionable(View view) {
        if (view == null || !view.isEnabled() || !view.isShown()) {
            return false;
        }

        if (view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }

        if (isPlayerContainer(view)) {
            return false;
        }

        if (view.isClickable() || view.isLongClickable()) {
            return true;
        }

        if (isPlayerControlView(view)) {
            return true;
        }

        return view.isFocusable() && hasSemanticLabel(view) && !isScrollContainer(view);
    }

    private static boolean isPlayerControlView(View view) {
        final String name = resourceName(view);
        if (name == null) {
            return false;
        }

        return name.startsWith("player_control_")
            || "player_overflow_button".equals(name)
            || "player_subtitle_button".equals(name)
            || "player_collapse_button".equals(name)
            || "fullscreen_button".equals(name)
            || "timestamps_container".equals(name);
    }

    private static boolean isPlayerContainer(View view) {
        final String name = resourceName(view);
        return "player_overlays".equals(name)
            || "youtube_controls_overlay".equals(name)
            || "floaty_bar_controls_view".equals(name)
            || "watch_player".equals(name)
            || "player_view".equals(name);
    }

    private static View chooseInitialTarget(List<View> candidates, ViewGroup root, View current) {
        if (candidates.isEmpty()) {
            return null;
        }

        for (View candidate : candidates) {
            if ("player_control_play_pause_replay_button_touch_area".equals(
                    resourceName(candidate))) {
                return candidate;
            }
        }

        final float anchorX;
        final float anchorY;
        if (current != null && isActionable(current)) {
            final int[] location = new int[2];
            current.getLocationInWindow(location);
            anchorX = location[0] + current.getWidth() / 2f;
            anchorY = location[1] + current.getHeight() / 2f;
        } else {
            anchorX = root.getWidth() / 2f;
            anchorY = root.getHeight() / 2f;
        }

        View best = candidates.get(0);
        float bestDistance = Float.MAX_VALUE;
        for (View candidate : candidates) {
            final int[] location = new int[2];
            candidate.getLocationInWindow(location);
            final float x = location[0] + candidate.getWidth() / 2f;
            final float y = location[1] + candidate.getHeight() / 2f;
            final float dx = x - anchorX;
            final float dy = y - anchorY;
            final float distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isScrollContainer(View view) {
        final String className = view.getClass().getName();
        return className.contains("RecyclerView")
            || className.contains("ScrollView")
            || className.contains("GridView")
            || className.contains("ListView")
            || className.contains("ViewPager");
    }

    private static boolean hasLargerActionableAncestor(View view, List<View> candidates) {
        ViewParent parent = view.getParent();
        while (parent instanceof View) {
            final View parentView = (View) parent;
            if (candidates.contains(parentView)
                && area(parentView) > area(view)) {
                final String parentEntryName = resourceName(parentView);
                final boolean playerContainer =
                    "player_overlays".equals(parentEntryName)
                    || "floaty_bar_controls_view".equals(parentEntryName)
                    || "youtube_controls_overlay".equals(parentEntryName);
                if (!playerContainer) {
                    return true;
                }
            }
            parent = parent.getParent();
        }
        return false;
    }

    private static long area(View view) {
        return (long) view.getWidth() * view.getHeight();
    }

    private static String resourceName(View view) {
        final int id = view.getId();
        if (id == View.NO_ID) {
            return null;
        }
        try {
            return view.getResources().getResourceEntryName(id);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static boolean hasSemanticLabel(View view) {
        final CharSequence contentDescription = view.getContentDescription();
        if (contentDescription != null && contentDescription.length() > 0) {
            return true;
        }

        if (view instanceof TextView) {
            final CharSequence text = ((TextView) view).getText();
            return text != null && text.length() > 0;
        }

        return false;
    }

    private static boolean isPlayerControlsHidden(ViewGroup root) {
        if (!isPlayerScreen(root)) {
            return false;
        }

        final View playPauseTouchArea = findViewByEntryName(
            root, "player_control_play_pause_replay_button_touch_area"
        );

        return playPauseTouchArea == null
            || !playPauseTouchArea.isShown()
            || playPauseTouchArea.getWidth() <= 0;
    }

    private static boolean isPlayerScreen(ViewGroup root) {
        return findViewByEntryName(root, "player_view") != null;
    }

    private static View findViewByEntryName(ViewGroup root, String entryName) {
        if (root == null) {
            return null;
        }

        final int childCount = root.getChildCount();
        for (int i = 0; i < childCount; i++) {
            final View child = root.getChildAt(i);
            final int id = child.getId();
            if (id != View.NO_ID) {
                try {
                    if (entryName.equals(child.getResources().getResourceEntryName(id))) {
                        return child;
                    }
                } catch (RuntimeException ignored) {
                    // Some views have non-resource ids.
                }
            }

            if (child instanceof ViewGroup) {
                final View nested = findViewByEntryName((ViewGroup) child, entryName);
                if (nested != null) {
                    return nested;
                }
            }
        }

        return null;
    }

    private static void synthesizeTap(View view) {
        final long downTime = SystemClock.uptimeMillis();
        final float x = view.getWidth() / 2f;
        final float y = view.getHeight() / 2f;

        final MotionEvent down = MotionEvent.obtain(
                downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0);
        final MotionEvent up = MotionEvent.obtain(
                downTime, downTime + 16, MotionEvent.ACTION_UP, x, y, 0);

        try {
            view.dispatchTouchEvent(down);
            view.dispatchTouchEvent(up);
        } finally {
            down.recycle();
            up.recycle();
        }
    }

    private static FocusIndicatorOverlay installOverlay(ViewGroup root) {
        final ViewGroup currentParent = overlayParent == null ? null : overlayParent.get();
        final FocusIndicatorOverlay current = overlay == null ? null : overlay.get();

        if (current != null && currentParent == root) {
            return current;
        }

        if (current != null && currentParent != null) {
            currentParent.removeView(current);
        }

        final FocusIndicatorOverlay created = new FocusIndicatorOverlay(root.getContext());
        overlay = new WeakReference<>(created);
        overlayParent = new WeakReference<>(root);

        final FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);

        root.addView(created, layoutParams);
        created.bringToFront();
        return created;
    }

    private static View currentOverlay() {
        return overlay == null ? null : overlay.get();
    }

    private static void clearFocus() {
        focusedView = null;

        final ViewGroup parent = overlayParent == null ? null : overlayParent.get();
        final FocusIndicatorOverlay current = overlay == null ? null : overlay.get();
        if (parent != null && current != null) {
            parent.removeView(current);
        }
        overlay = null;
        overlayParent = null;
    }

    private static String describeDirection(int direction) {
        switch (direction) {
            case View.FOCUS_UP:
                return "UP";
            case View.FOCUS_DOWN:
                return "DOWN";
            case View.FOCUS_LEFT:
                return "LEFT";
            case View.FOCUS_RIGHT:
                return "RIGHT";
            default:
                return "UNKNOWN";
        }
    }

    private static String describe(View view) {
        if (view == null) {
            return "null";
        }

        final StringBuilder builder = new StringBuilder();
        builder.append(view.getClass().getSimpleName());
        builder.append('@');
        builder.append(Integer.toHexString(System.identityHashCode(view)));

        final int id = view.getId();
        if (id != View.NO_ID) {
            builder.append(" id=");
            builder.append(Integer.toHexString(id));
            try {
                builder.append(':');
                builder.append(view.getResources().getResourceEntryName(id));
            } catch (RuntimeException ignored) {
                // Some views have non-resource ids.
            }
        }

        final int[] location = new int[2];
        view.getLocationInWindow(location);
        builder.append(" bounds=[");
        builder.append(location[0]);
        builder.append(',');
        builder.append(location[1]);
        builder.append("][");
        builder.append(location[0] + view.getWidth());
        builder.append(',');
        builder.append(location[1] + view.getHeight());
        builder.append(']');

        final CharSequence contentDescription = view.getContentDescription();
        if (contentDescription != null && contentDescription.length() > 0) {
            builder.append(" contentDescription=");
            builder.append(contentDescription);
        }

        return builder.toString();
    }
}
