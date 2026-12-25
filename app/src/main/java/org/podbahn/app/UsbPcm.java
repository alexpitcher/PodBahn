package org.podbahn.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import java.io.IOException;

/** Worker-owned stereo bridge. Never reuse a recorder across detach or focus loss. */
final class UsbPcm implements AutoCloseable {
    private final AudioRecord source;
    private final AudioTrack sink;
    private final int inputId;
    private final short[] block = new short[2048];
    private volatile boolean stopped;
    volatile boolean received;
    private volatile float gain; // Starts silent, even for full-scale USB PCM.

    UsbPcm(Context context, AudioDeviceInfo input, AudioDeviceInfo output, int rate) throws IOException {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw new IOException("capture permission unavailable");
        if (!input.isSource() || input.getType()!=AudioDeviceInfo.TYPE_USB_DEVICE ||
            !output.isSink() || output.getType()!=AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            (rate!=44100 && rate!=48000)) throw new IOException("invalid audio route");
        inputId=input.getId();
        AudioFormat.Builder fmt=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate);
        source=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
            .setAudioFormat(fmt.setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
            .setBufferSizeInBytes(32768).build();
        AudioTrack track=null;
        try {
            track=new AudioTrack.Builder().setAudioAttributes(attributes())
                .setAudioFormat(fmt.setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(32768).build();
            if (!source.setPreferredDevice(input) || !track.setPreferredDevice(output))
                throw new IOException("audio preference denied");
            sink=track;
        } catch (RuntimeException | IOException ex) {
            if (track!=null) track.release();
            source.release();
            throw ex;
        }
    }
    static AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }
    void setGain(float level) {
        if (!(level>=0 && level<=1)) throw new IllegalArgumentException("gain");
        gain=level;
    }
    private void verify() throws IOException {
        AudioDeviceInfo in=source.getRoutedDevice(), out=sink.getRoutedDevice();
        if (in==null || in.getId()!=inputId || out==null ||
                out.getType()!=AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            throw new IOException("audio route lost");
    }
    void pump() throws IOException {
        if (stopped) return;
        source.startRecording();
        sink.play();
        if (source.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IOException("record failed");
        while (!stopped) {
            verify();
            int count=source.read(block,0,block.length,AudioRecord.READ_NON_BLOCKING);
            if (count==0) { android.os.SystemClock.sleep(5); continue; }
            if (count<0 || count%2!=0) throw new IOException("capture failed");
            verify();
            if (stopped) return;
            float level=gain;
            for (int i=0;i<count;i++) block[i]=(short)(block[i]*level);
            for (int offset=0;offset<count && !stopped;) {
                int n=sink.write(block,offset,count-offset,AudioTrack.WRITE_NON_BLOCKING);
                if (n==0) { android.os.SystemClock.sleep(5); continue; }
                if (n<0) throw new IOException("output failed");
                offset+=n;
                received=true;
            }
        }
    }
    void stop() { stopped=true; gain=0; }
    public void close() {
        stop();
        source.release();
        sink.release();
    }
}
