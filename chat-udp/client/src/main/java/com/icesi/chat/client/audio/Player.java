package com.icesi.chat.client.audio;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

/**
 * Player sin bind fijo:
 * - Crea socket UDP efímero (no usa el puerto del bridge).
 * - Envía "HELLO" al bridge para registrarse y luego recibe audio.
 */
public class Player {
    private final AudioFormat format = new AudioFormat(44100, 16, 1, true, true);
    private final InetAddress bridgeHost;
    private final int bridgePort;

    public Player(int bridgePort) throws Exception {
        // Si el server está en otra IP, cámbialo aquí.
        this.bridgeHost = InetAddress.getByName("127.0.0.1");
        this.bridgePort = bridgePort;
    }

    public void loop() throws Exception {
        DataLine.Info infoSpeaker = new DataLine.Info(SourceDataLine.class, format);
        SourceDataLine speaker = (SourceDataLine) AudioSystem.getLine(infoSpeaker);
        speaker.open();
        speaker.start();

        try (DatagramSocket sock = new DatagramSocket()) {
            // Registrar mi endpoint en el bridge
            byte[] hello = "HELLO".getBytes();
            sock.send(new DatagramPacket(hello, hello.length, bridgeHost, bridgePort));

            byte[] buf = new byte[1024];
            DatagramPacket p = new DatagramPacket(buf, buf.length);

            while (!Thread.currentThread().isInterrupted()) {
                sock.receive(p);
                speaker.write(p.getData(), 0, p.getLength());
            }
        } finally {
            speaker.drain();
            speaker.stop();
            speaker.close();
        }
    }
}