package com.icesi.chat.client.audio;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;

/** Toma audio del micrófono y lo envía por UDP (chunks de 1024 bytes). */
public class CapturerUdpSender {
    AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                                     44100.0f, 16, 1, 2,
                                     44100.0f, false);



    public void streamTo(InetAddress host, int port) throws Exception {
        DataLine.Info infoMic = new DataLine.Info(TargetDataLine.class, format);
        TargetDataLine mic = (TargetDataLine) AudioSystem.getLine(infoMic);
        mic.open(format);
        mic.start();

        DatagramSocket socket = new DatagramSocket();
        byte[] buffer = new byte[1024];

        try {
            while (true) {
                int n = mic.read(buffer, 0, buffer.length);
                if (n > 0) {
                    DatagramPacket p = new DatagramPacket(buffer, n, host, port);
                    socket.send(p);
                }
            }
        } finally {
            mic.stop(); mic.close();
            socket.close();
        }
    }
}