package com.newlink.kboardtest.touchprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.SparseArray;
import android.util.Xml;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.StringWriter;
import java.util.List;
import org.xmlpull.v1.XmlSerializer;

/** Test-only read-only observer. Unlike getWindows(), includes secondary displays. */
public final class MultiDisplaySnapshotProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) { start(); }
    private String value(CharSequence s) { return s == null ? "" : s.toString(); }
    private void node(XmlSerializer xml, AccessibilityNodeInfo n) throws Exception {
        if (n == null) return;
        Rect r = new Rect(); n.getBoundsInScreen(r);
        xml.startTag(null, "node");
        xml.attribute(null, "text", value(n.getText()));
        xml.attribute(null, "content-desc", value(n.getContentDescription()));
        xml.attribute(null, "package", value(n.getPackageName()));
        xml.attribute(null, "class", value(n.getClassName()));
        xml.attribute(null, "visible", Boolean.toString(n.isVisibleToUser()));
        xml.attribute(null, "focused", Boolean.toString(n.isFocused()));
        xml.attribute(null, "selection-start", Integer.toString(n.getTextSelectionStart()));
        xml.attribute(null, "selection-end", Integer.toString(n.getTextSelectionEnd()));
        xml.attribute(null, "bounds", "["+r.left+","+r.top+"]["+r.right+","+r.bottom+"]");
        for (int i=0; i<n.getChildCount(); i++) {
            AccessibilityNodeInfo child=n.getChild(i); node(xml,child);
            if (child != null) child.recycle();
        }
        xml.endTag(null, "node");
    }
    @Override public void onStart() {
        Bundle result=new Bundle(); int code=0;
        try {
            UiAutomation ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo info=ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
            StringWriter out=new StringWriter(); XmlSerializer xml=Xml.newSerializer(); xml.setOutput(out);
            xml.startTag(null,"hierarchy");
            SparseArray<List<AccessibilityWindowInfo>> all=ui.getWindowsOnAllDisplays();
            for (int i=0; i<all.size(); i++) {
                for (AccessibilityWindowInfo w:all.valueAt(i)) {
                    xml.startTag(null,"window");
                    xml.attribute(null,"display",Integer.toString(all.keyAt(i)));
                    xml.attribute(null,"type",Integer.toString(w.getType()));
                    AccessibilityNodeInfo root=w.getRoot(); node(xml,root);
                    if (root!=null) root.recycle();
                    xml.endTag(null,"window"); w.recycle();
                }
            }
            xml.endTag(null,"hierarchy"); xml.flush(); result.putString("xml",out.toString());
        } catch (Throwable e) { code=1; result.putString("error",e.toString()); }
        finish(code,result);
    }
}
