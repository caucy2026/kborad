package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Start a blank drag, move toward the docking edge, then interrupt with a second finger. */
public final class BlankCancelProbe extends Instrumentation {
    private Bundle args; private UiAutomation ui; private long down; private float x,y;
    @Override public void onCreate(Bundle value){args=value;start();}
    private void send(int action,int count){
        MotionEvent.PointerProperties[] pp=new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] cc=new MotionEvent.PointerCoords[count];
        for(int i=0;i<count;i++){
            pp[i]=new MotionEvent.PointerProperties();pp[i].id=i;pp[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            cc[i]=new MotionEvent.PointerCoords();cc[i].x=x-i*200;cc[i].y=y;cc[i].pressure=1;cc[i].size=.05f;
        }
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,count,pp,cc,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        boolean ok=ui.injectInputEvent(e,true);e.recycle();
        if(!ok)throw new IllegalStateException("Injection rejected");SystemClock.sleep(100);
    }
    @Override public void onStart(){
        Bundle result=new Bundle();int code=0;ui=getUiAutomation();down=SystemClock.uptimeMillis();
        x=Float.parseFloat(args.getString("x"));y=Float.parseFloat(args.getString("y"));
        try{
            send(MotionEvent.ACTION_DOWN,1);
            y+=Float.parseFloat(args.getString("dy"));send(MotionEvent.ACTION_MOVE,1);
            send(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2);
            send(MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2);
            y-=60;send(MotionEvent.ACTION_MOVE,1);send(MotionEvent.ACTION_UP,1);
            result.putString("result","complete");
        }catch(Throwable e){code=1;result.putString("error",e.toString());try{send(MotionEvent.ACTION_CANCEL,1);}catch(Throwable ignored){}}
        finish(code,result);
    }
}
