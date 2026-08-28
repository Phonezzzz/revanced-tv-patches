package app.revanced.extension.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * A translucent highlight that is drawn around the currently focused view.
 *
 * <p>The overlay is deliberately non-interactive: it never consumes touches or key events and is
 * invisible to accessibility services, so it cannot change the existing mouse/touch behaviour.
 */
final class FocusIndicatorOverlay extends View {
    private static final float STROKE_WIDTH_DP = 3f;
    private static final float CORNER_RADIUS_DP = 12f;
    private static final int FILL_COLOR = 0x1AFFFFFF;      // very light white
    private static final int BORDER_COLOR = 0xFFE53935;    // red

    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float strokeWidth;
    private final float cornerRadius;
    private final RectF bounds = new RectF();
    private final int[] targetLocation = new int[2];
    private final int[] selfLocation = new int[2];

    private View target;

    FocusIndicatorOverlay(Context context) {
        super(context);

        final float density = getResources().getDisplayMetrics().density;
        strokeWidth = STROKE_WIDTH_DP * density;
        cornerRadius = CORNER_RADIUS_DP * density;

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(strokeWidth);
        borderPaint.setColor(BORDER_COLOR);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(FILL_COLOR);

        setFocusable(false);
        setClickable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setWillNotDraw(false);
    }

    void showFor(View target) {
        this.target = target;
        invalidate();
    }

    void hide() {
        this.target = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (target == null || !target.isShown()) {
            return;
        }

        target.getLocationOnScreen(targetLocation);
        getLocationOnScreen(selfLocation);

        final float left = targetLocation[0] - selfLocation[0];
        final float top = targetLocation[1] - selfLocation[1];
        final float right = left + target.getWidth();
        final float bottom = top + target.getHeight();

        bounds.set(left, top, right, bottom);
        bounds.inset(-strokeWidth / 2f, -strokeWidth / 2f);

        canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, fillPaint);
        canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, borderPaint);
    }
}
