package io.github.arseniiyamnii.study;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

public class AxisRefreshLayout extends SwipeRefreshLayout {
    private final int slop;
    private float startX;
    private float startY;
    private boolean horizontal;

    public AxisRefreshLayout(Context context) {
        super(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = ev.getX();
                startY = ev.getY();
                horizontal = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (horizontal) return false;
                float dx = Math.abs(ev.getX() - startX);
                float dy = Math.abs(ev.getY() - startY);
                if (dx > slop / 2f && dx > dy) {
                    horizontal = true;
                    return false;
                }
                if (dy < dx * 2f) return false;
                break;
            default:
                break;
        }
        return super.onInterceptTouchEvent(ev);
    }
}
