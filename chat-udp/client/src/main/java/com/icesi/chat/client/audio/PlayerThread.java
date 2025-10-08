package com.icesi.chat.client.audio;

import java.util.LinkedList;
import java.util.Queue;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

public class PlayerThread extends Thread{

    private static final Queue<byte[]> audioBytes = new LinkedList<>();
    private boolean isPlay;
    private SourceDataLine speaker;

    public PlayerThread(AudioFormat format)throws Exception{
        DataLine.Info infoSpeaker = new DataLine.Info(SourceDataLine.class, format);
        speaker = (SourceDataLine)AudioSystem.getLine(infoSpeaker);
        speaker.open(format);
        speaker.start();
    }

    public void setPlay(boolean isPlay) { this.isPlay = isPlay; }

    public void play(byte[] batch){
        synchronized (audioBytes) { audioBytes.add(batch); }
    }

    @Override
    public void run() {
        while (true) {
            try {
                if (isPlay) {
                    byte[] current = null;
                    synchronized (audioBytes) { current = audioBytes.poll(); }
                    if(current != null){
                        speaker.write(current, 0, current.length);
                    } else {
                        Thread.yield();
                    }
                } else {
                    Thread.sleep(50);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}