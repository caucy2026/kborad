package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import java.io.File;
import java.io.FileOutputStream;

/** Capture real held/released pixels without adding a diagnostic path to KBoard. */
public final class BlankDragProbe extends Instrumentation {
    private Bundle args;
    private UiAutomation ui;
    private long down;
    @Override public void onCreate(Bundle value) { args=value; start(); }
    private float n(String key) { return Float.parseFloat(args.getString(key)); }
    private void send(int action,float x,float y) {
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        boolean ok=ui.injectInputEvent(e,true);e.recycle();
        if(!ok)throw new IllegalStateException("Touch injection rejected");
        SystemClock.sleep(120);
    }
    private void shot(String label, Bundle result) throws Exception {
        Bitmap bitmap=ui.takeScreenshot();
        if(bitmap==null)throw new IllegalStateException("No screenshot");
        File file=new File(getTargetContext().getExternalFilesDir(null),label+".png");
        try(FileOutputStream out=new FileOutputStream(file)) {
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IllegalStateException("PNG failed");
        }
        bitmap.recycle();result.putString(label,file.getAbsolutePath());
    }
    @Override public void onStart() {
        Bundle result=new Bundle();int code=0;ui=getUiAutomation();
        float x=n("x"),y=n("y"),dx=n("dx"),dy=n("dy");down=SystemClock.uptimeMillis();
        try {
            shot("before",result);
            send(MotionEvent.ACTION_DOWN,x,y);shot("down",result);
            send(MotionEvent.ACTION_MOVE,x+dx,y+dy);shot("held",result);
            send("true".equals(args.getString("cancel"))?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x+dx,y+dy);
            shot("released",result);result.putString("result","complete");
        }catch(Throwable e){code=1;result.putString("error",e.toString());}
        finally { if(code!=0)try{send(MotionEvent.ACTION_CANCEL,x+dx,y+dy);}catch(Throwable ignored){} }
        finish(code,result);
    }
}
