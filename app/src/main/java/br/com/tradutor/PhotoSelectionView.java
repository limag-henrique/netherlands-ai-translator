package br.com.tradutor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class PhotoSelectionView extends View {
    static final class Segment {
        final String text;
        final RectF bounds;
        boolean selected;

        Segment(String text, RectF bounds) {
            this.text = text;
            this.bounds = new RectF(bounds);
        }
    }

    interface Listener {
        void selectionChanged(String text, int selectedCount, int totalCount);
    }

    private static final float MIN_ZOOM = 1f;
    private static final float MAX_ZOOM = 4.5f;
    private static final float DOUBLE_TAP_ZOOM = 2.4f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF imageRect = new RectF();
    private final RectF tempRect = new RectF();
    private final Path clipPath = new Path();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private final float touchSlop;
    private final float density;

    private List<Segment> segments = new ArrayList<>();
    private Bitmap bitmap;
    private Listener listener;
    private boolean darkMode;
    private boolean fullScreen;

    private float zoom = 1f;
    private float panX;
    private float panY;
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private boolean dragging;
    private boolean scaling;

    PhotoSelectionView(Context context) {
        super(context);
        setWillNotDraw(false);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        strokePaint.setStyle(Paint.Style.STROKE);
        badgeTextPaint.setTextSize(10f * getResources().getDisplayMetrics().scaledDensity);
        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setFakeBoldText(true);
        setContentDescription("Foto capturada com textos selecionáveis");

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                scaling = true;
                dragging = false;
                requestParentInterceptDisallow(true);
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float nextZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
                if (Math.abs(nextZoom - zoom) > 0.001f) {
                    float focusX = detector.getFocusX();
                    float focusY = detector.getFocusY();
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    float scaleChange = nextZoom / zoom;
                    panX = (focusX - cx) - ((focusX - cx) - panX) * scaleChange;
                    panY = (focusY - cy) - ((focusY - cy) - panY) * scaleChange;
                    zoom = nextZoom;
                    clampPan();
                    invalidate();
                }
                return true;
            }

            @Override public void onScaleEnd(ScaleGestureDetector detector) {
                scaling = false;
                if (zoom <= 1.02f) resetZoom();
            }
        });
        scaleDetector.setQuickScaleEnabled(false);

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent event) {
                if (bitmap == null || bitmap.isRecycled()) return false;
                if (zoom > 1.15f) {
                    resetZoom();
                } else {
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    float nextZoom = DOUBLE_TAP_ZOOM;
                    panX = -(event.getX() - cx) * (nextZoom - 1f);
                    panY = -(event.getY() - cy) * (nextZoom - 1f);
                    zoom = nextZoom;
                    clampPan();
                    invalidate();
                }
                return true;
            }

            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                return toggleSegmentAt(event.getX(), event.getY());
            }
        });
    }

    void setFullScreen(boolean fullScreen) {
        this.fullScreen = fullScreen;
        setWillNotDraw(false);
        requestLayout();
        invalidate();
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setDarkMode(boolean darkMode) {
        this.darkMode = darkMode;
        invalidate();
    }

    void setPhoto(Bitmap newBitmap, List<Segment> detected) {
        bitmap = newBitmap;
        setContentDescription("Foto capturada");
        segments = new ArrayList<>(sortReadingOrder(detected));
        if (segments.size() == 1) {
            segments.get(0).selected = true;
        }
        resetZoom();
        requestLayout();
        invalidate();
        notifySelection();
    }

    void bindSharedState(Bitmap sharedBitmap, List<Segment> sharedSegments) {
        bitmap = sharedBitmap;
        segments = sharedSegments;
        resetZoom();
        requestLayout();
        invalidate();
    }

    List<Segment> getSegments() {
        return segments;
    }

    Bitmap getBitmap() {
        return bitmap;
    }

    void clearPhoto() {
        bitmap = null;
        segments = new ArrayList<>();
        resetZoom();
        invalidate();
    }

    void resetZoom() {
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    void selectAll() {
        for (Segment segment : segments) segment.selected = true;
        invalidate();
        notifySelection();
    }

    void clearSelection() {
        for (Segment segment : segments) segment.selected = false;
        invalidate();
        notifySelection();
    }

    int selectedCount() {
        int count = 0;
        for (Segment segment : segments) if (segment.selected) count++;
        return count;
    }

    int totalCount() {
        return segments.size();
    }

    String selectedText() {
        StringBuilder builder = new StringBuilder();
        for (Segment segment : segments) {
            if (!segment.selected) continue;
            if (builder.length() > 0) builder.append('\n');
            builder.append(segment.text);
        }
        return builder.toString();
    }

    static List<Segment> sortReadingOrder(List<Segment> input) {
        List<Segment> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.<Segment>comparingDouble(s -> s.bounds.top)
            .thenComparingDouble(s -> s.bounds.left));
        List<Segment> ordered = new ArrayList<>(sorted.size());
        int i = 0;
        while (i < sorted.size()) {
            List<Segment> row = new ArrayList<>();
            Segment first = sorted.get(i++);
            row.add(first);
            float rowHeight = Math.max(12f, first.bounds.height());
            float rowCenter = first.bounds.centerY();
            while (i < sorted.size()) {
                Segment candidate = sorted.get(i);
                if (Math.abs(candidate.bounds.centerY() - rowCenter) <= rowHeight * 0.55f) {
                    row.add(candidate);
                    i++;
                } else {
                    break;
                }
            }
            row.sort(Comparator.comparingDouble(s -> s.bounds.left));
            ordered.addAll(row);
        }
        return ordered;
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (fullScreen) {
            int height = MeasureSpec.getSize(heightMeasureSpec);
            setMeasuredDimension(width, Math.max(Math.round(300 * density), height));
            return;
        }
        if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0 || width <= 0) {
            setMeasuredDimension(width, Math.round(320 * density));
            return;
        }
        float ratio = (float) bitmap.getHeight() / (float) bitmap.getWidth();
        int desired = Math.round(width * ratio);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int minHeight = Math.round(280 * density);
        int maxHeight = Math.max(Math.round(480 * density), Math.round(screenH * 0.62f));
        setMeasuredDimension(width, Math.max(minHeight, Math.min(maxHeight, desired)));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || bitmap.isRecycled()) return;
        float viewW = getWidth();
        float viewH = getHeight();
        if (viewW <= 0f || viewH <= 0f) return;
        float bmpW = bitmap.getWidth();
        float bmpH = bitmap.getHeight();
        float scale = Math.min(viewW / bmpW, viewH / bmpH);
        float drawW = bmpW * scale;
        float drawH = bmpH * scale;
        float left = (viewW - drawW) / 2f;
        float top = (viewH - drawH) / 2f;
        imageRect.set(left, top, left + drawW, top + drawH);

        float cx = viewW / 2f;
        float cy = viewH / 2f;
        canvas.save();
        if (fullScreen) {
            canvas.translate(cx + panX, cy + panY);
            canvas.scale(zoom, zoom);
            canvas.translate(-cx, -cy);
            canvas.drawBitmap(bitmap, null, imageRect, null);
        } else {
            float corner = 16f * density;
            clipPath.reset();
            clipPath.addRoundRect(0, 0, viewW, viewH, corner, corner, Path.Direction.CW);
            canvas.clipPath(clipPath);
            canvas.translate(cx + panX, cy + panY);
            canvas.scale(zoom, zoom);
            canvas.translate(-cx, -cy);
            canvas.drawBitmap(bitmap, null, imageRect, null);
        }

        if (!segments.isEmpty()) {
            scrimPaint.setColor(0x160a1224);
            canvas.drawRect(imageRect, scrimPaint);
        }

        int selectedCount = selectedCount();
        int selectedFill = 0x5effc42e; // translucent marigold
        int selectedStroke = 0xffffc42e;
        int unselectedFill = darkMode ? 0x2e18233c : 0x3bffffff;
        int unselectedStroke = darkMode ? 0xb8f3f6fc : 0xc8ffffff;
        float invZoom = 1f / Math.max(1f, zoom);
        float radius = 5f * density * invZoom;
        float badgeRadius = 8.5f * density * invZoom;
        boolean showBadges = selectedCount > 0 && selectedCount <= 8;
        int order = 0;

        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            mapBox(segment.bounds, scale, left, top, tempRect);
            float hPx = tempRect.height() * zoom;
            // Subtle inward trim prevents closely stacked lines from colliding visually
            float inset = Math.min(tempRect.height() * 0.08f, 0.8f * density * invZoom);
            tempRect.inset(-0.5f * density * invZoom, inset);
            fillPaint.setColor(segment.selected ? selectedFill : unselectedFill);
            strokePaint.setColor(segment.selected ? selectedStroke : unselectedStroke);
            strokePaint.setStrokeWidth((segment.selected ? 2.1f : 1.15f) * density * invZoom);
            canvas.drawRoundRect(tempRect, radius, radius, fillPaint);
            canvas.drawRoundRect(tempRect, radius, radius, strokePaint);
            if (segment.selected) {
                order++;
                if (showBadges && hPx >= 24f * density) {
                    badgePaint.setColor(0xff1b4fd8);
                    float bx = Math.max(imageRect.left + badgeRadius, tempRect.left - badgeRadius * 0.35f);
                    float by = Math.max(imageRect.top + badgeRadius, tempRect.top + tempRect.height() * 0.5f);
                    canvas.drawCircle(bx, by, badgeRadius, badgePaint);
                    badgeTextPaint.setColor(0xffffffff);
                    badgeTextPaint.setTextSize(9.5f * getResources().getDisplayMetrics().scaledDensity * invZoom);
                    float textY = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f;
                    canvas.drawText(String.valueOf(order), bx, textY, badgeTextPaint);
                }
            }
        }
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (bitmap == null || bitmap.isRecycled()) return false;
        int action = event.getActionMasked();
        boolean multiTouch = event.getPointerCount() > 1;
        if (multiTouch || zoom > 1.02f || scaling) {
            requestParentInterceptDisallow(true);
        }

        scaleDetector.onTouchEvent(event);
        if (!scaling && !multiTouch && action != MotionEvent.ACTION_POINTER_DOWN && action != MotionEvent.ACTION_POINTER_UP) {
            gestureDetector.onTouchEvent(event);
        }

        if (action == MotionEvent.ACTION_DOWN) {
            downX = lastX = event.getX();
            downY = lastY = event.getY();
            dragging = false;
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            dragging = false;
            requestParentInterceptDisallow(true);
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            dragging = false;
            if (event.getPointerCount() >= 2) {
                int upIndex = event.getActionIndex();
                int keep = upIndex == 0 ? 1 : 0;
                downX = lastX = event.getX(keep);
                downY = lastY = event.getY(keep);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (multiTouch || scaling || scaleDetector.isInProgress()) {
                requestParentInterceptDisallow(true);
                dragging = false;
                return true;
            }
            float x = event.getX();
            float y = event.getY();
            float dx = x - lastX;
            float dy = y - lastY;
            if (!dragging && Math.hypot(x - downX, y - downY) > touchSlop && zoom > 1.02f) {
                dragging = true;
                requestParentInterceptDisallow(true);
            }
            if (dragging) {
                panX += dx;
                panY += dy;
                clampPan();
                invalidate();
            }
            lastX = x;
            lastY = y;
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            scaling = false;
            requestParentInterceptDisallow(false);
            return true;
        }
        return true;
    }

    private boolean toggleSegmentAt(float viewX, float viewY) {
        if (bitmap == null || segments.isEmpty()) return false;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        // Map screen touch back through pan/zoom into unzoomed view space
        float x = (viewX - cx - panX) / zoom + cx;
        float y = (viewY - cy - panY) / zoom + cy;
        float scale = imageRect.width() / Math.max(1f, bitmap.getWidth());

        // Pass 1: exact bounding box hit (smallest area wins)
        Segment hit = null;
        float bestArea = Float.MAX_VALUE;
        for (Segment segment : segments) {
            mapBox(segment.bounds, scale, imageRect.left, imageRect.top, tempRect);
            if (tempRect.contains(x, y)) {
                float area = tempRect.width() * tempRect.height();
                if (area < bestArea) {
                    bestArea = area;
                    hit = segment;
                }
            }
        }
        // Pass 2: closest line within a tight unscaled screen margin (never jumps far onto a neighbor)
        if (hit == null) {
            float maxDist = 7f * density / zoom;
            float bestDist = maxDist;
            for (Segment segment : segments) {
                mapBox(segment.bounds, scale, imageRect.left, imageRect.top, tempRect);
                float dx = x < tempRect.left ? tempRect.left - x : (x > tempRect.right ? x - tempRect.right : 0f);
                float dy = y < tempRect.top ? tempRect.top - y : (y > tempRect.bottom ? y - tempRect.bottom : 0f);
                float dist = (float) Math.hypot(dx, dy);
                if (dist <= bestDist) {
                    bestDist = dist;
                    hit = segment;
                }
            }
        }
        if (hit != null) {
            hit.selected = !hit.selected;
            invalidate();
            notifySelection();
            performClick();
            return true;
        }
        return false;
    }

    float getZoom() {
        return zoom;
    }

    private void clampPan() {
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return;
        float maxPanX = Math.max(0f, (imageRect.width() * zoom - getWidth()) / 2f + 24f * density);
        float maxPanY = Math.max(0f, (imageRect.height() * zoom - getHeight()) / 2f + 24f * density);
        if (imageRect.width() * zoom <= getWidth()) {
            maxPanX = Math.max(0f, (getWidth() * (zoom - 1f)) * 0.25f);
        }
        if (imageRect.height() * zoom <= getHeight()) {
            maxPanY = Math.max(0f, (getHeight() * (zoom - 1f)) * 0.25f);
        }
        panX = Math.max(-maxPanX, Math.min(maxPanX, panX));
        panY = Math.max(-maxPanY, Math.min(maxPanY, panY));
    }

    private void requestParentInterceptDisallow(boolean disallow) {
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    private void mapBox(RectF src, float scale, float offsetX, float offsetY, RectF out) {
        out.set(
            offsetX + src.left * scale,
            offsetY + src.top * scale,
            offsetX + src.right * scale,
            offsetY + src.bottom * scale
        );
    }

    private void notifySelection() {
        if (listener != null) {
            listener.selectionChanged(selectedText(), selectedCount(), segments.size());
        }
    }
}
