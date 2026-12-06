package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.quicksettings.TileService;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

/** Exercises the native layouts and local debugging recovery in disposable role emulators. */
final class PointerScreensCheck {
    final Instrumentation test;
    final Context ctx;
    Activity page;
    PointerScreensCheck(Instrumentation test) { this.test=test; ctx=test.getTargetContext(); }

    void run(boolean puck) {
        Bundle result=new Bundle();
        try {
            require("ranchu".equals(Build.HARDWARE),"Use a disposable emulator");
            if (puck) {
                for (String[] entry:new String[][]{{"MANUFACTURER","XREAL"},{"DEVICE","axrpuck"}}) {
                    java.lang.reflect.Field field=Build.class.getField(entry[0]);
                    field.setAccessible(true); field.set(null,entry[1]);
                }
            }
            ControllerConnections.set(ctx,ControllerSelector.Source.BLUETOOTH,true);
            ControllerConnections.set(ctx,ControllerSelector.Source.NETWORK,true);
            PointerSettings tuning = new PointerSettings(ctx);
            tuning.resetTuning();
            require(tuning.speed() == (puck ? 11 : 7) && tuning.countsPerRadian(0) == tuning.countsPerRadian(4),
                    "Default pointer speed must be independent of turn rate");
            ctx.getSharedPreferences("pointer_ui",0).edit().putString("source",puck?"PUCK":"NETWORK").commit();
            if (puck) ctx.getSharedPreferences("local_pairing",0).edit().putBoolean("paired",true).putInt("port",1).commit();
            else new RemoteTarget("127.0.0.1",1).select(ctx);
            page=test.startActivitySync(new Intent(ctx,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if (puck) puck(); else phone();
            result.putString("screens","PASS");
        } catch (Throwable error) { result.putString("error",android.util.Log.getStackTraceString(error)); }
        finally { if (page!=null) test.runOnMainSync(page::finish); }
        test.finish(result.containsKey("error")?Activity.RESULT_CANCELED:Activity.RESULT_OK,result);
    }
    private void phone() throws Exception {
        capture("phone-pointer");
        require(visible("Pointer speed"),"Phone tuning");
        click("Connections"); capture("phone-connections");
        click("Wi-Fi · Paired"); click("Connection details");
        click("Pair again or change Aura");
        click("View example"); require(visible("Hide example"),"Pairing example");
        click("Connections");
        RemoteTarget.forget(ctx);
        ControllerConnections.set(ctx,ControllerSelector.Source.BLUETOOTH,false);
        ctx.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(ctx.getPackageName()));
        click("Add connection"); capture("phone-add");
        click("Aura puck · Wi-Fi"); require(visible("Pair with Aura"),"First pairing");
        capture("phone-pair");
    }
    private void puck() throws Exception {
        require(!PairActivity.wirelessOff(ctx),"Enable Wireless debugging on fixture before check");
        capture("puck-pointer");
        require(visible("Paired") && !visible("Ready to start"),"Saved pairing must not claim live readiness");
        click("Start pointer");
        waitFor(()->PointerService.session.running(),"Start on working local connection");
        click("Stop pointer");
        waitFor(()->!PointerService.session.started(),"Stop puck");
        wireless(false);
        require(visible("Open Wireless debugging") && !visible("Start pointer"),"Debugging off blocks start");
        capture("puck-debugging-off");
        IntentFilter filter=new IntentFilter(TileService.ACTION_QS_TILE_PREFERENCES);
        Instrumentation.ActivityMonitor settings=test.addMonitor(filter,
                new Instrumentation.ActivityResult(Activity.RESULT_OK,null),true);
        click("Open Wireless debugging");
        test.removeMonitor(settings);
        require(settings.getHits()==1,"Direct system Wireless debugging link");
        // Exercise a late start delivered after the system transport has gone down.
        ctx.startForegroundService(new Intent(ctx,PointerService.class).setAction(PointerService.HANDOFF));
        waitFor(()->PointerService.puckNeedsConnection && !PointerService.session.started(),"Transport failure reported");
        wireless(true);
        waitFor(()->visible("Retry connection") && visible("Open Wireless debugging"),"Recovery on pointer screen");
        capture("puck-recovery");
        click("Retry connection");
        waitFor(()->PointerService.session.running() && !PointerService.puckNeedsConnection,"Retry restores pointing");
        click("Stop pointer");
    }
    private void wireless(boolean on) throws Exception {
        android.os.ParcelFileDescriptor fd=test.getUiAutomation().executeShellCommand("settings put global adb_wifi_enabled "+(on?"1":"0"));
        try(java.io.InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd)){while(in.read()!=-1) {}}
        waitFor(()->PairActivity.wirelessOff(ctx)!=on,"Wireless debugging switch");
        test.waitForIdleSync(); SystemClock.sleep(450);
    }
    private void waitFor(java.util.function.BooleanSupplier condition,String message) {
        long end=SystemClock.elapsedRealtime()+30000;
        while(SystemClock.elapsedRealtime()<end && !condition.getAsBoolean()) SystemClock.sleep(100);
        require(condition.getAsBoolean(),message+" ("+PointerService.session.message+")");
    }
    private void click(String label) {
        boolean[] found={false};
        long end=SystemClock.elapsedRealtime()+3500;
        while (!found[0] && SystemClock.elapsedRealtime()<end) {
            test.runOnMainSync(()->found[0]=SettingsCheck.clickWindow(label));
            if(!found[0]) SystemClock.sleep(70);
        }
        require(found[0],"Missing action "+label);
        test.waitForIdleSync();
    }
    private boolean visible(String label) {
        boolean[] found={false};
        test.runOnMainSync(()->{
            for (View window:android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                ArrayList<View> hits=new ArrayList<>();
                window.findViewsWithText(hits,label,View.FIND_VIEWS_WITH_TEXT);
                for (View hit:hits) if(hit.isShown() && hit instanceof TextView && label.contentEquals(((TextView)hit).getText())) found[0]=true;
            }
        });
        return found[0];
    }
    private void capture(String name) throws Exception {
        test.waitForIdleSync(); SystemClock.sleep(400);
        Bitmap image=test.getUiAutomation().takeScreenshot();
        try(FileOutputStream out=new FileOutputStream(new File(ctx.getExternalFilesDir(null),name+".png"))) {
            require(image.compress(Bitmap.CompressFormat.PNG,100,out),"Screenshot");
        } finally { image.recycle(); }
    }
    private static void require(boolean pass,String message) { if(!pass) throw new AssertionError(message); }
}
