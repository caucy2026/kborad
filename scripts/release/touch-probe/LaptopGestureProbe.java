package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

/** Test-only five-finger hold, through the system gesture recognizer on the lower display. */
public final class LaptopGestureProbe extends Instrumentation {
    private Bundle args;
    private UiAutomation ui;
    private long down;
    private int displayId;
    private void send(int action, int count) throws Exception {
        MotionEvent.PointerProperties[] p = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] c = new MotionEvent.PointerCoords[count];
        for (int i=0; i<count; i++) {
            p[i]=new MotionEvent.PointerProperties(); p[i].id=i;
            p[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            c[i]=new MotionEvent.PointerCoords(); c[i].x=620+i*120; c[i].y=500+(i%2)*80;
            c[i].pressure=1; c[i].size=.05f;
        }
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,count,p,c,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        InputEvent.class.getMethod("setDisplayId",int.class).invoke(e,displayId);
        boolean ok=ui.injectInputEvent(e,true);e.recycle();
        if(!ok) throw new IllegalStateException("Gesture injection rejected");
    }
    @Override public void onCreate(Bundle value) { args=value; start(); }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0;
        try {
            ui=getUiAutomation(); displayId=Integer.parseInt(args.getString("display","2"));
            down=SystemClock.uptimeMillis();send(MotionEvent.ACTION_DOWN,1);
            for(int n=2;n<=5;n++) { SystemClock.sleep(40);send(MotionEvent.ACTION_POINTER_DOWN|((n-1)<<8),n); }
            SystemClock.sleep(4000);
            for(int n=5;n>=2;n--) { send(MotionEvent.ACTION_POINTER_UP|((n-1)<<8),n);SystemClock.sleep(30); }
            send(MotionEvent.ACTION_UP,1);
            result.putString("result","five-finger-stream-complete; verify actual mode separately");
        } catch(Throwable e) {
            code=1;result.putString("error",e.toString());
            try { send(MotionEvent.ACTION_CANCEL,1); } catch(Throwable ignored) {}
        }
        finish(code,result);
    }
}
