package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Regression: original drag finger lifts before a second finger; no intervening MOVE. */
public final class PrimaryLiftProbe extends Instrumentation {
    private Bundle args;
    private UiAutomation ui;
    private long start;
    private float x, y;
    private final StringBuilder trace = new StringBuilder();
    @Override public void onCreate(Bundle value) { args=value; start(); }
    private void send(int action, int[] ids, float[] xs) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] coordinates = new MotionEvent.PointerCoords[ids.length];
        for (int i=0; i<ids.length; i++) {
            properties[i]=new MotionEvent.PointerProperties();
            properties[i].id=ids[i]; properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            coordinates[i]=new MotionEvent.PointerCoords();
            coordinates[i].x=xs[i]; coordinates[i].y=y;
            coordinates[i].pressure=1; coordinates[i].size=.05f;
        }
        MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,
            ids.length,properties,coordinates,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        boolean accepted=ui.injectInputEvent(event,true); event.recycle();
        trace.append(action).append(':').append(java.util.Arrays.toString(ids))
            .append('@').append(java.util.Arrays.toString(xs)).append(':').append(accepted).append(';');
        if (!accepted) throw new IllegalStateException("Rejected input");
        SystemClock.sleep(60);
    }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0;
        try {
            ui=getUiAutomation(); x=Float.parseFloat(args.getString("x"));
            y=Float.parseFloat(args.getString("y")); start=SystemClock.uptimeMillis();
            send(MotionEvent.ACTION_DOWN,new int[]{0},new float[]{x});
            send(MotionEvent.ACTION_MOVE,new int[]{0},new float[]{x+4});
            send(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),new int[]{0,1},new float[]{x+4,x+150});
            send(MotionEvent.ACTION_POINTER_UP,new int[]{0,1},new float[]{x+4,x+150});
            send(MotionEvent.ACTION_UP,new int[]{1},new float[]{x+150});
            result.putString("result","balanced-primary-lift-complete");
        } catch (Throwable e) {
            code=1; result.putString("error",e.toString());
            try { send(MotionEvent.ACTION_CANCEL,new int[]{1},new float[]{x+150}); } catch(Throwable ignored) {}
        }
        result.putString("trace",trace.toString()); finish(code,result);
    }
}
