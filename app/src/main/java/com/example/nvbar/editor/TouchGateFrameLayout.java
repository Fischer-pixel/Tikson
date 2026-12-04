package com.example.nvbar.editor;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** 非消除模式下拦截画布触摸，防止误画笔迹 */
public class TouchGateFrameLayout extends FrameLayout {
    private boolean touchEnabled = true;

    public TouchGateFrameLayout(Context context) {
        super(context);
    }

    public TouchGateFrameLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setTouchEnabled(boolean enabled) {
        touchEnabled = enabled;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return !touchEnabled || super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return !touchEnabled || super.onTouchEvent(event);
    }
}
