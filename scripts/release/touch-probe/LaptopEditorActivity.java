package com.newlink.kboardtest.touchprobe;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Disposable local input target. Never sends text to a remote desktop or real document. */
public final class LaptopEditorActivity extends Activity {
    private TextView keyStatus;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(40,40,40,40);
        TextView title=new TextView(this);title.setText("KBoard laptop regression — local disposable editor");root.addView(title);
        EditText edit=new EditText(this);edit.setSingleLine(false);edit.setMinLines(4);edit.setHint("Laptop test input");edit.setContentDescription("Laptop test input");
        root.addView(edit,new LinearLayout.LayoutParams(-1,300));
        keyStatus=new TextView(this);keyStatus.setText("No hardware key received");root.addView(keyStatus);
        setContentView(root);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        keyStatus.setText("key="+e.getKeyCode()+" action="+e.getAction()+" device="+e.getDeviceId()+" source="+e.getSource());
        return super.dispatchKeyEvent(e);
    }
}
