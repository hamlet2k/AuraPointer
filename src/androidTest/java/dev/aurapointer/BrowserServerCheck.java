package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.BindException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class BrowserServerCheck {
    static void run(Instrumentation test) {
        List<String> reports = new ArrayList<>();
        List<Integer> pans = new ArrayList<>();
        List<Float> contacts = new ArrayList<>();
        List<String> edits = new ArrayList<>();
        List<AuraNavigation> actions = new ArrayList<>();
        BrowserPadServer server = new BrowserPadServer("127.0.0.1",null,"page","script",
                (b,x,y,w,pan) -> { reports.add(b+","+x+","+y+","+w); pans.add(pan); }, contacts::add, actions::add, (n,t,p,e) -> edits.add(n+"|"+t+"|"+p+"|"+e), () -> reports.add("center"), () -> {});
        Bundle result = new Bundle();
        try {
            server.start(2000, true);
            require(server.getListeningPort() == 8765, "fixed browser port");
            require(server.details().matches("(?s).*\\nBrowser code  [0-9]{6}"), "browser invitation");
            String code = server.details().substring(server.details().length()-6);
            String origin = "http://127.0.0.1:"+server.getListeningPort();
            String pair = "X-Aura-Code: "+code+"\r\n";
            require(post(server,"/pair","http://example.invalid",pair).startsWith("403"),"cross-origin pairing");
            String ok = post(server,"/pair",origin,pair);
            require(ok.startsWith("200"),"pair");
            require(server.details().startsWith("Browser connected") && !server.details().contains("Browser code"), "connected status");
            String auth = "Authorization: Bearer "+ok.substring(4)+"\r\n";
            require(post(server,"/pair",origin,pair).startsWith("409"),"second controller");
            String move = "X-Aura-Sequence: 1\r\nX-Aura-Input: 1,12,-4,0;0,0,0,1,-3\r\n";
            require(post(server,"/input",origin,move).startsWith("401"),"unpaired input");
            require(post(server,"/input",origin,auth+move.replace("0,0,0,1","0,400,0,0")).startsWith("400")
                    && reports.isEmpty(),"invalid batch delivered a partial report");
            require(post(server,"/input",origin,auth+move).startsWith("200") && reports.size()==2,"motion and scroll");
            require(pans.equals(java.util.Arrays.asList(0, -3)), "legacy frame plus horizontal wheel");
            require(post(server,"/input",origin,auth+move).startsWith("409") && reports.size()==2,"duplicate input");
            int sequence = 2;
            for (AuraNavigation action : AuraNavigation.values()) {
                String nav = "X-Aura-Sequence: "+sequence+"\r\nX-Aura-Action: "+action.name()+"\r\n";
                require(post(server,"/navigate",origin,nav).startsWith("401"),"unpaired navigation");
                require(post(server,"/navigate","http://example.invalid",auth+nav).startsWith("403"),"foreign origin");
                require(post(server,"/navigate",origin,auth+nav.replace(action.name(),"UNKNOWN")).startsWith("400"),"unknown action");
                require(post(server,"/navigate",origin,auth+nav).startsWith("200"),"navigation");
                require(post(server,"/navigate",origin,auth+nav).startsWith("409"),"duplicate navigation");
                require(actions.size()==sequence-1 && actions.get(actions.size()-1)==action,"unexpected navigation");
                sequence++;
            }
            require(post(server,"/ping",origin,auth).startsWith("200"),"heartbeat without an empty input header");
            require(post(server,"/ping",origin,"").startsWith("401"),"unpaired heartbeat");
            String edit = "X-Aura-Sequence: "+(sequence++)+"\r\nX-Aura-Key: paste\r\n";
            String spanish = "¿Mañana? ¡Sí!";
            require(post(server, "/type", origin, edit, spanish).startsWith("401"), "unpaired typing");
            require(post(server, "/type", origin, auth+edit, spanish).startsWith("200"), "Spanish Unicode");
            require(post(server, "/type", origin, auth+edit, spanish).startsWith("409"), "duplicate edit");
            require(edits.size()==1 && edits.get(0).equals("0|"+spanish+"|true|false"), "typed once");
            for (String special : new String[]{"backspace", "enter"}) {
                require(post(server, "/type", origin, auth+"X-Aura-Sequence: "+(sequence++)+"\r\nX-Aura-Key: "+special+"\r\n").startsWith("200"), special);
            }
            require(edits.get(1).equals("1||false|false") && edits.get(2).equals("0||false|true"), "editing keys");
            require(post(server, "/type", origin, auth+"X-Aura-Sequence: "+(sequence++)+"\r\nX-Aura-Key: text\r\n", "a".repeat(513)).startsWith("400"), "oversized text");
            String center = auth+"X-Aura-Sequence: "+(sequence++)+"\r\n";
            require(post(server,"/recenter",origin,center).startsWith("200") && reports.get(2).equals("center"),"recenter");
            require(post(server,"/recenter",origin,center).startsWith("409"),"duplicate recenter");
            require(post(server,"/input",origin,auth+"X-Aura-Sequence: "+sequence+"\r\nX-Aura-Input: 1,0,0,0\r\n").startsWith("200"),"drag");
            server.tick(android.os.SystemClock.elapsedRealtime()+BrowserPadServer.RELEASE_AFTER_MS+100);
            require(reports.get(4).equals("0,0,0,0") && post(server,"/ping",origin,auth).startsWith("200"),"idle button released while paired");
            String zoom = "X-Aura-Sequence: "+(++sequence)+"\r\nX-Aura-Input: p,120;p,180;p,80\r\n";
            require(post(server,"/input",origin,zoom).startsWith("401"), "unpaired pinch");
            require(post(server,"/input",origin,auth+zoom.replace("p,80","p,9000")).startsWith("400") && contacts.isEmpty(), "invalid pinch batch");
            require(post(server,"/input",origin,auth+zoom).startsWith("200") && contacts.equals(java.util.Arrays.asList(120f,180f,80f)), "ordered pinch");
            server.tick(android.os.SystemClock.elapsedRealtime()+BrowserPadServer.RELEASE_AFTER_MS+100);
            require(contacts.get(3)==0f, "abandoned pinch lifted");
            String hands = "X-Aura-Sequence: "+(++sequence)+"\r\nX-Aura-Input: h,1;p,45\r\n";
            require(post(server,"/input",origin,auth+hands).startsWith("200") && contacts.size()==4 && server.status()==ControllerSelector.Status.HANDS, "hands mutes pinch");
            require(post(server,"/input",origin,auth+"X-Aura-Sequence: "+(++sequence)+"\r\nX-Aura-Input: h,0;p,40;p,0\r\n").startsWith("200")
                    && contacts.size()==6 && server.status()==ControllerSelector.Status.ACTIVE, "resume and lift");
            server.tick(android.os.SystemClock.elapsedRealtime()+BrowserPadServer.SESSION_GRACE_MS+100);
            require(post(server,"/ping",origin,auth).startsWith("401"),"abandoned session expired");
            require(server.details().matches("(?s).*\\nBrowser code  [0-9]{6}"), "next browser invitation");
            require(post(server,"/input",origin,auth+move).startsWith("401"),"revoked browser session");
            checkRestart(server, origin);
            result.putString("browser","Fixed port, restart, pairing, navigation, input ordering, scrolling and revocation passed");
            test.finish(Activity.RESULT_OK,result);
        } catch (Exception error) {
            result.putString("error",error.toString());
            test.finish(Activity.RESULT_CANCELED,result);
        } finally { server.stop(); }
    }
    private static void checkRestart(BrowserPadServer first, String bookmark) throws Exception {
        String details = first.details();
        String paired = post(first, "/pair", bookmark, "X-Aura-Code: " + details.substring(details.length() - 6) + "\r\n");
        require(paired.startsWith("200"), "paired before stop");
        String previousAuth = "Authorization: Bearer " + paired.substring(4) + "\r\n";
        BrowserPadServer next = new BrowserPadServer("127.0.0.1", null, "page", "script", (b,x,y,w,pan) -> {}, span -> {}, action -> {}, (n,t,p,e) -> {}, () -> {}, () -> {});
        try {
            next.start(2000, true);
            throw new IllegalStateException("Occupied port opened a second listener");
        } catch (BindException expected) {
            require(first.isAlive(), "occupied port interrupted the first session");
        } finally {
            next.stop();
        }
        first.stop();
        next = new BrowserPadServer("127.0.0.1", null, "page", "script", (b,x,y,w,pan) -> {}, span -> {}, action -> {}, (n,t,p,e) -> {}, () -> {}, () -> {});
        try {
            next.start(2000, true);
            details = next.details();
            require(details.contains("\n" + bookmark + "\n"), "same bookmark after restart");
            require(post(next, "/input", bookmark, previousAuth).startsWith("401"), "old session rejected after restart");
            require(post(next, "/pair", bookmark, "X-Aura-Code: " + details.substring(details.length() - 6) + "\r\n")
                    .startsWith("200"), "new browser session at saved address");
        } finally {
            next.stop();
        }
    }
    private static void require(boolean value,String message) {
        if (!value) throw new IllegalStateException(message);
    }
    private static String post(BrowserPadServer server,String path,String origin,String headers) throws Exception {
        return post(server,path,origin,headers,"");
    }
    private static String post(BrowserPadServer server,String path,String origin,String headers,String input) throws Exception {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        try (Socket socket = new Socket("127.0.0.1",server.getListeningPort())) {
            socket.setSoTimeout(3000);
            String request = "POST "+path+" HTTP/1.1\r\nHost: 127.0.0.1:"+server.getListeningPort()
                    +"\r\nOrigin: "+origin+"\r\n"+headers+"Connection: close\r\nContent-Length: "+bytes.length+"\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(bytes);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
            String status = in.readLine().split(" ")[1];
            String line;
            while ((line=in.readLine())!=null && !line.isEmpty()) { /* headers */ }
            String body=in.readLine();
            return status+" "+(body==null ? "" : body);
        }
    }
}
