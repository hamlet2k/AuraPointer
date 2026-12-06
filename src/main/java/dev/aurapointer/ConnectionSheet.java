package dev.aurapointer;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.*;
import static dev.aurapointer.ControllerUi.*;

final class ConnectionSheet {
    private final Activity owner;
    private final Dialog dialog;
    private final LinearLayout rows;

    ConnectionSheet(Activity owner, String title) {
        this.owner=owner;
        dialog=new Dialog(owner);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE); dialog.setTitle(title);
        LinearLayout sheet=new LinearLayout(owner); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(shape(owner,0xff25343a,owner.getColor(R.color.panel_border),18));
        sheet.setPadding(dp(owner,16),dp(owner,12),dp(owner,16),dp(owner,18));
        android.view.View handle=new android.view.View(owner);
        handle.setBackground(shape(owner,0xff809899,0,2));
        LinearLayout.LayoutParams handleSize=new LinearLayout.LayoutParams(dp(owner,36),dp(owner,4));
        handleSize.gravity=Gravity.CENTER_HORIZONTAL; sheet.addView(handle,handleSize);
        TextView heading=text(owner,title,21,true); heading.setAccessibilityHeading(true);
        heading.setPadding(0,dp(owner,14),0,dp(owner,12)); sheet.addView(heading);
        rows=new LinearLayout(owner); rows.setOrientation(LinearLayout.VERTICAL);
        rows.setBackgroundResource(R.drawable.pointer_panel); rows.setClipToOutline(true);
        ScrollView scroll=new ScrollView(owner); scroll.addView(rows); sheet.addView(scroll);
        dialog.setContentView(sheet);
    }
    void option(int icon, String name, String sub, Runnable action) {
        if (rows.getChildCount()>0) line(rows);
        rows.addView(item(owner,icon,name,sub,"",()->{dialog.dismiss();action.run();}),-1,-2);
    }
    void show() {
        dialog.show();
        Window w=dialog.getWindow();
        w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(Math.min(owner.getWindow().getDecorView().getWidth(),dp(owner,540)),-2);
    }
}
