package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Test-only balanced drag: final MOVE equals UP; distinguishes endpoint sampling loss. */
public final class SettledDragProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle value) { args=value; start(); }
    @Override public void onStart() {
        Bundle result=new Bundle(); StringBuilder trace=new StringBuilder(); int code=0;
        UiAutomation ui=getUiAutomation();
        float x=Float.parseFloat(args.getString("x")), y=Float.parseFloat(args.getString("y"));
        float dx=Float.parseFloat(args.getString("dx")), dy=Float.parseFloat(args.getString("dy"));
        long start=SystemClock.uptimeMillis();
        try {
            int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
            float[] progress={0,.5f,1,1};
            for(int i=0;i<actions.length;i++) {
                float px=x+dx*progress[i], py=y+dy*progress[i];
                MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),actions[i],px,py,0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                boolean accepted=ui.injectInputEvent(e,true); e.recycle();
                trace.append(actions[i]).append('@').append(px).append(',').append(py).append(':').append(accepted).append(';');
                if(!accepted)throw new IllegalStateException("Touch injection rejected");
                SystemClock.sleep(60);
            }
            result.putString("result","balanced-settled-drag-complete");
        } catch(Throwable e) {
            code=1;result.putString("error",e.toString());
            MotionEvent cancel=MotionEvent.obtain(start,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,x,y,0);
            cancel.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(cancel,true);cancel.recycle();
        }
        result.putString("trace",trace.toString());finish(code,result);
    }
}
