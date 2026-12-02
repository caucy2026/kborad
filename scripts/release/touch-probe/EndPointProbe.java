package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Deliberately distinct final MOVE and UP coordinates detect dropped release displacement. */
public final class EndPointProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle args) { this.args=args; start(); }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0; StringBuilder trace=new StringBuilder();
        UiAutomation ui=getUiAutomation(); long start=SystemClock.uptimeMillis();
        float x=Float.parseFloat(args.getString("x")), y=Float.parseFloat(args.getString("y"));
        float dx=Float.parseFloat(args.getString("dx")), dy=Float.parseFloat(args.getString("dy"));
        try {
            int end="true".equals(args.getString("cancel"))?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP;
            int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,end};
            float[] progress={0,.5f,1};
            for(int i=0;i<3;i++) {
                MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),actions[i],x+dx*progress[i],y+dy*progress[i],0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                boolean ok=ui.injectInputEvent(e,true); e.recycle();
                trace.append(actions[i]).append(':').append(progress[i]).append(':').append(ok).append(';');
                if(!ok) throw new IllegalStateException("Rejected input");
                SystemClock.sleep(40);
            }
            result.putString("result","balanced-stream-complete");
        } catch(Throwable e) { code=1; result.putString("error",e.toString()); }
        result.putString("trace",trace.toString()); finish(code,result);
    }
}
