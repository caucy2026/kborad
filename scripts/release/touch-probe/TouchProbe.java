package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Balanced two-pointer stream through the real window dispatch, never an internal drag call. */
public final class TouchProbe extends Instrumentation {
    private Bundle args;
    private long downTime;
    private UiAutomation ui;
    private float x0, y0, x1, y1;
    private StringBuilder trace = new StringBuilder();
    @Override public void onCreate(Bundle args) { this.args = args; start(); }
    private float number(String name) { return Float.parseFloat(args.getString(name)); }
    private void send(int action, int count) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i=0;i<count;i++) {
            props[i]=new MotionEvent.PointerProperties(); props[i].id=i;
            props[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            coords[i]=new MotionEvent.PointerCoords(); coords[i].x=i==0?x0:x1; coords[i].y=i==0?y0:y1;
            coords[i].pressure=1; coords[i].size=.05f;
        }
        long now=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(downTime,now,action,count,props,coords,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        boolean accepted=ui.injectInputEvent(event,true); event.recycle();
        trace.append(action).append('@').append(now-downTime).append(':').append(accepted).append(';');
        if (!accepted) throw new IllegalStateException("Touch injection rejected");
    }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0;
        try {
            ui=getUiAutomation(); x0=number("x0"); y0=number("y0"); x1=number("x1"); y1=number("y1");
            float start=x1, dx=number("dx");
            downTime=SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN,1); SystemClock.sleep(40);
            send(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),2);
            for(int i=1;i<=6;i++) { SystemClock.sleep(20); x1=start+dx*i/6; send(MotionEvent.ACTION_MOVE,2); }
            send(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),2);
            SystemClock.sleep(30); send(MotionEvent.ACTION_UP,1);
            result.putString("result","balanced-stream-complete");
        } catch (Throwable e) {
            code=1; result.putString("error",e.toString());
            try { send(MotionEvent.ACTION_CANCEL,1); } catch(Throwable ignored) {}
        }
        result.putString("trace",trace.toString()); finish(code,result);
    }
}
