package dev.aurapointer;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.function.Consumer;
import static dev.aurapointer.ControllerUi.*;

/** Both native roles use the same navigation; a wide puck window puts the tabs in the header. */
final class AppNav extends LinearLayout {
    private final FrameLayout top;
    private final LinearLayout tabs, tabLine;
    private final TextView role;
    private final TextView[] titles = new TextView[2];
    private final View[] markers = new View[2];
    private final boolean puck;
    private boolean wide, connections, styled;

    AppNav(Context c, boolean puck, Consumer<Boolean> navigate, Runnable help) {
        super(c);
        this.puck=puck;
        setOrientation(VERTICAL);
        top=new FrameLayout(c);
        addView(top,-1,dp(c,54));
        LinearLayout brand=new LinearLayout(c);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(brand,new FrameLayout.LayoutParams(-2,-1,Gravity.START));
        TextView title=text(c,"Aura Pointer",21,true);
        android.graphics.drawable.Drawable mark=c.getDrawable(R.drawable.aura_mark);
        mark.setBounds(0,0,dp(c,29),dp(c,29));
        title.setCompoundDrawablesRelative(mark,null,null,null); title.setCompoundDrawablePadding(dp(c,8));
        brand.addView(title);
        role=text(c,"Aura puck",15,false);
        role.setPaddingRelative(dp(c,16),0,0,0);
        role.setVisibility(GONE); brand.addView(role);
        ImageButton info=new ImageButton(c,null,android.R.attr.borderlessButtonStyle);
        info.setImageResource(R.drawable.ic_pad_help); info.setContentDescription("Help"); info.setTooltipText("Help");
        info.setOnClickListener(v->help.run());
        top.addView(info,new FrameLayout.LayoutParams(dp(c,48),dp(c,48),Gravity.END|Gravity.CENTER_VERTICAL));
        tabLine=new LinearLayout(c);
        addView(tabLine,-1,-2);
        tabs=new LinearLayout(c);
        tabLine.addView(tabs,-1,-2);
        for (int i=0;i<2;i++) {
            boolean manage=i==1;
            LinearLayout cell=new LinearLayout(c); cell.setOrientation(VERTICAL); cell.setGravity(Gravity.CENTER);
            interactive(cell); cell.setFocusable(true);
            cell.setContentDescription(manage ? "Connections" : "Pointer");
            cell.setOnClickListener(v->navigate.accept(manage));
            tabs.addView(cell,new LayoutParams(0,dp(c,48),1));
            titles[i]=text(c,manage ? "Connections" : "Pointer",15,true);
            titles[i].setGravity(Gravity.CENTER);
            cell.addView(titles[i],-2,dp(c,42));
            markers[i]=new View(c);
            markers[i].setBackground(shape(c,c.getColor(R.color.mint),0,2));
            cell.addView(markers[i],dp(c,52),dp(c,3));
        }
        line(this);
        select(false);
    }
    void select(boolean manage) {
        if (styled && connections==manage) return;
        styled=true;
        connections=manage;
        for (int i=0;i<2;i++) {
            boolean active=(i==1)==manage;
            int color=getContext().getColor(active ? R.color.mint : R.color.muted);
            TextView t=titles[i];
            t.setTextColor(color); t.setCompoundDrawablePadding(dp(getContext(),7));
            t.setCompoundDrawablesRelative(icon(getContext(),i==0?R.drawable.ic_nav_pointer:R.drawable.ic_nav_link,17,color),null,null,null);
            View cell=tabs.getChildAt(i); cell.setSelected(active);
            if (wide && active) cell.setBackground(shape(getContext(),0xff29433f,0,8)); else interactive(cell);
            markers[i].setVisibility(active && !wide ? VISIBLE : INVISIBLE);
        }
    }
    @Override protected void onMeasure(int w,int h) {
        boolean next=puck && MeasureSpec.getSize(w)>=dp(getContext(),740);
        if (wide!=next) {
            wide=next;
            ((ViewGroup)tabs.getParent()).removeView(tabs);
            if (wide) top.addView(tabs,new FrameLayout.LayoutParams(dp(getContext(),270),dp(getContext(),48),Gravity.CENTER));
            else tabLine.addView(tabs,-1,-2);
            tabs.setBackground(wide ? shape(getContext(),0xff142024,getContext().getColor(R.color.panel_border),10) : null);
            tabLine.setVisibility(wide?GONE:VISIBLE); role.setVisibility(wide?VISIBLE:GONE);
            styled=false;
            select(connections);
        }
        super.onMeasure(w,h);
    }
}
