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
        List<AuraNavigation> actions = new ArrayList<>();
        BrowserPadServer server = new BrowserPadServer("127.0.0.1",null,"page","script",
                (b,x,y,w) -> reports.add(b+","+x+","+y+","+w), actions::add, () -> {});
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
            String move = "X-Aura-Sequence: 1\r\nX-Aura-Input: 1,12,-4,0;0,0,0,1\r\n";
            require(post(server,"/input",origin,move).startsWith("401"),"unpaired input");
            require(post(server,"/input",origin,auth+move.replace("0,0,0,1","0,400,0,0")).startsWith("400")
                    && reports.isEmpty(),"invalid batch delivered a partial report");
            require(post(server,"/input",origin,auth+move).startsWith("200") && reports.size()==2,"motion and scroll");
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
            require(post(server,"/leave",origin,auth).startsWith("200") && reports.get(2).equals("0,0,0,0"),"button release");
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
        BrowserPadServer next = new BrowserPadServer("127.0.0.1", null, "page", "script", (b,x,y,w) -> {}, action -> {}, () -> {});
        try {
            next.start(2000, true);
            throw new IllegalStateException("Occupied port opened a second listener");
        } catch (BindException expected) {
            require(first.isAlive(), "occupied port interrupted the first session");
        } finally {
            next.stop();
        }
        first.stop();
        next = new BrowserPadServer("127.0.0.1", null, "page", "script", (b,x,y,w) -> {}, action -> {}, () -> {});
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
        try (Socket socket = new Socket("127.0.0.1",server.getListeningPort())) {
            socket.setSoTimeout(3000);
            String request = "POST "+path+" HTTP/1.1\r\nHost: 127.0.0.1:"+server.getListeningPort()
                    +"\r\nOrigin: "+origin+"\r\n"+headers+"Connection: close\r\nContent-Length: 0\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
            String status = in.readLine().split(" ")[1];
            String line;
            while ((line=in.readLine())!=null && !line.isEmpty()) { /* headers */ }
            String body=in.readLine();
            return status+" "+(body==null ? "" : body);
        }
    }
}
