package com.icesi.chat.server;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

public class VoiceCallBridge {

    private static final Map<String, VoiceCallBridge> BRIDGES = Collections.synchronizedMap(new HashMap<>());

    public static VoiceCallBridge get(String chatId) {
        return BRIDGES.computeIfAbsent(chatId, k -> new VoiceCallBridge());
    }

    public static void stop(String chatId) {
        VoiceCallBridge b = BRIDGES.remove(chatId);
        if (b != null) b.stop();
    }

    private DatagramSocket socket;
    private final HashSet<InetSocketAddress> peers = new HashSet<>();
    private volatile boolean running = false;

    public synchronized void ensure(int port) throws Exception {
        if (running) return;
        socket = new DatagramSocket(port);
        running = true;

        Thread t = new Thread(() -> {
            byte[] buf = new byte[2048];
            System.out.println("[UDP] Bridge on " + port);
            try {
                while (running) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    socket.receive(p);
                    InetSocketAddress src = new InetSocketAddress(p.getAddress(), p.getPort());
                    synchronized (peers) { peers.add(src); }

                    // reenvío a todos menos el emisor
                    synchronized (peers) {
                        for (InetSocketAddress dst : peers) {
                            if (dst.equals(src)) continue;
                            DatagramPacket out = new DatagramPacket(p.getData(), p.getLength(), dst.getAddress(), dst.getPort());
                            socket.send(out);
                        }
                    }
                }
            } catch (Exception ignored) {} finally { try { socket.close(); } catch (Exception ignored) {} }
        }, "udp-bridge-" + port);
        t.setDaemon(true);
        t.start();
    }

    public synchronized void stop() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        peers.clear();
    }
}