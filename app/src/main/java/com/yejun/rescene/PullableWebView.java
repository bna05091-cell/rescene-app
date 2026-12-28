package com.yejun.rescene;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewParent;
import android.webkit.WebView;

/**
 * WebView with a lightweight pull-to-refresh gesture that only arms when the page is at the very top
 * (canScrollVertically(-1) == false) and the drag is mostly vertical.
 */
public class PullableWebView extends WebView {

    public interface OnPullListener {
        void onPull(float pullDp, boolean ready);

        /** refresh == true when released past the trigger threshold. */
        void onRelease(boolean refresh);
    }

    private static final float TRIGGER_DP = 64f;
    private static final float RESISTANCE = 0.55f;

    private final float density;
    private OnPullListener listener;
    private boolean refreshEnabled = true;
    private boolean tracking;
    private boolean pulling;
    private float startX;
    private float startY;
    private float lastPullDp;

    public PullableWebView(Context context) {
        this(context, null);
    }

    public PullableWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    public void setOnPullListener(OnPullListener l) {
        this.listener = l;
    }

    public void setRefreshEnabled(boolean enabled) {
        this.refreshEnabled = enabled;
        if (!enabled) {
            tracking = false;
            pulling = false;
        }
    }

    public boolean isRefreshEnabled() {
        return refreshEnabled;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (listener == null || !refreshEnabled) return super.onTouchEvent(e);
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = !canScrollVertically(-1);
                pulling = false;
                lastPullDp = 0f;
                startX = x;
                startY = y;
                break;
            case MotionEvent.ACTION_MOVE:
                if (tracking && !pulling) {
                    float dy = y - startY;
                    float dx = Math.abs(x - startX);
                    if (dy > 12f * density && dy > dx * 1.4f && !canScrollVertically(-1)) {
                        pulling = true;
                        ViewParent p = getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (pulling) {
                    float dy = Math.max(0f, y - startY);
                    lastPullDp = dy / density * RESISTANCE;
                    listener.onPull(lastPullDp, lastPullDp >= TRIGGER_DP);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pulling) {
                    boolean refresh = e.getActionMasked() == MotionEvent.ACTION_UP
                            && lastPullDp >= TRIGGER_DP;
                    pulling = false;
                    tracking = false;
                    lastPullDp = 0f;
                    listener.onRelease(refresh);
                    return true;
                }
                tracking = false;
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }
}
