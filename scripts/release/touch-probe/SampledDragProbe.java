package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Bounded single-finger input stream for seeded drag exploration; no key hooks. */
public final class SampledDragProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle value) { args=value; start(); }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0, acceptedCount=0;
        UiAutomation ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        float x=Float.parseFloat(args.getString("x")), y=Float.parseFloat(args.getString("y"));
        float dx=Float.parseFloat(args.getString("dx")), dy=Float.parseFloat(args.getString("dy"));
        int steps=Integer.parseInt(args.getString("steps","32"));
        long start=SystemClock.uptimeMillis();
        try {
            if (steps<1 || steps>128 || Math.abs(dx)>100 || Math.abs(dy)>100)
                throw new IllegalArgumentException("Out of bounded gesture scope");
            for (int i=0;i<steps+2;i++) {
                int action=i==0?MotionEvent.ACTION_DOWN:i==steps+1?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE;
                float fraction=Math.min(i,steps)/(float)steps;
                MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x+dx*fraction,y+dy*fraction,0);
                event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                boolean accepted=ui.injectInputEvent(event,true);event.recycle();
                if (!accepted) throw new IllegalStateException("Touch event rejected at "+i);
                acceptedCount++;SystemClock.sleep(8);
            }
            result.putString("result","balanced-sampled-drag-complete");
        } catch(Throwable error) {
            code=1;result.putString("error",error.toString());
            MotionEvent cancel=MotionEvent.obtain(start,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,x,y,0);
            cancel.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(cancel,true);cancel.recycle();
        }
        result.putInt("accepted_events",acceptedCount);result.putLong("elapsed_ms",SystemClock.uptimeMillis()-start);
        finish(code,result);
    }
}
