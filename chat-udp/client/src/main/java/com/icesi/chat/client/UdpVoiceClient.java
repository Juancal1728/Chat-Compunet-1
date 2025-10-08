package com.icesi.chat.client;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

public class UdpVoiceClient {
    private final DatagramSocket sock;

    public UdpVoiceClient(int localPort) throws Exception {
        this.sock = new DatagramSocket(localPort);
    }

    public void send(InetAddress host, int port, byte[] data) throws Exception {
        int CH = 1024;
        for (int i = 0; i < data.length; i += CH) {
            int len = Math.min(CH, data.length - i);
            DatagramPacket p = new DatagramPacket(data, i, len, host, port);
            sock.send(p);
        }
    }
}