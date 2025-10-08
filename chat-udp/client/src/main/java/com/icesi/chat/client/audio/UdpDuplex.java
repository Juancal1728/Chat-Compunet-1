package com.icesi.chat.client.audio;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

public class UdpDuplex {

    private final DatagramSocket socket;
    private final InetAddress bridgeHost;
    private final int bridgePort;

    private final AudioFormat format;
    private TargetDataLine mic;
    private SourceDataLine speaker;

    public UdpDuplex(InetAddress bridgeHost, int bridgePort) throws Exception {
        this.bridgeHost = bridgeHost;
        this.bridgePort = bridgePort;
        // socket efímero: el puente contestará a este puerto de origen
        this.socket = new DatagramSocket();
        // formato compatible (little-endian = false)
        this.format = new AudioFormat(44100f, 16, 1, true, false);
    }

    public void start() throws Exception {
        // mic
        DataLine.Info micInfo = new DataLine.Info(TargetDataLine.class, format);
        mic = (TargetDataLine) AudioSystem.getLine(micInfo);
        mic.open(format);
        mic.start();

        // speaker
        DataLine.Info spkInfo = new DataLine.Info(SourceDataLine.class, format);
        speaker = (SourceDataLine) AudioSystem.getLine(spkInfo);
        speaker.open(format);
        speaker.start();

        Thread tx = new Thread(() -> {
            byte[] buf = new byte[1024];
            try {
                while (!socket.isClosed()) {
                    int n = mic.read(buf, 0, buf.length);
                    if (n > 0) {
                        DatagramPacket p = new DatagramPacket(buf, n, bridgeHost, bridgePort);
                        socket.send(p);
                    }
                }
            } catch (Exception ignored) {}
        }, "udp-duplex-tx");
        tx.setDaemon(true);
        tx.start();

        Thread rx = new Thread(() -> {
            byte[] buf = new byte[2048];
            try {
                while (!socket.isClosed()) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    socket.receive(p);
                    speaker.write(p.getData(), 0, p.getLength());
                }
            } catch (Exception ignored) {}
        }, "udp-duplex-rx");
        rx.setDaemon(true);
        rx.start();
    }

    public void stop() {
        try { if (mic != null) mic.close(); } catch (Exception ignored) {}
        try { if (speaker != null) speaker.close(); } catch (Exception ignored) {}
        try { socket.close(); } catch (Exception ignored) {}
    }
}