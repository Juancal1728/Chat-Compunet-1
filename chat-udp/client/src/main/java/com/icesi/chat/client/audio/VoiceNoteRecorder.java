package com.icesi.chat.client.audio;

import java.io.ByteArrayOutputStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;

/** Graba N segundos a memoria (PCM 16-bit mono 44.1k) para enviar por TCP. */
public class VoiceNoteRecorder {
    private final AudioFormat format = new AudioFormat(44100, 16, 1, true, true);

    public byte[] recordSeconds(int seconds) throws Exception {
        TargetDataLine mic = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, format));
        mic.open(format); mic.start();

        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        long end = System.currentTimeMillis() + (seconds * 1000L);

        while (System.currentTimeMillis() < end) {
            int n = mic.read(buffer, 0, buffer.length);
            if (n > 0) bout.write(buffer, 0, n);
        }

        mic.stop(); mic.close();
        return bout.toByteArray();
    }
}