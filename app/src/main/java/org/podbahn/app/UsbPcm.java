package org.podbahn.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import java.io.IOException;

/** The Android ends of the stereo bridge. Never reuse a recorder across detach or focus loss. */
final class UsbPcm {
    static PcmPump open(Context context, AudioDeviceInfo input, AudioDeviceInfo output, int rate) throws IOException {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw new IOException("capture permission unavailable");
        // A null output leaves the choice to Android's media routing.
        if (!input.isSource() || !isUsb(input) || (output!=null && (!output.isSink() || isUsb(output))) ||
            (rate!=44100 && rate!=48000)) throw new IOException("invalid audio route");
        int inputId=input.getId();
        AudioFormat.Builder fmt=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate);
        AudioRecord source=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
            .setAudioFormat(fmt.setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
            .setBufferSizeInBytes(32768).build();
        AudioTrack track=null;
        try {
            track=new AudioTrack.Builder().setAudioAttributes(attributes())
                .setAudioFormat(fmt.setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(32768).build();
            if (!source.setPreferredDevice(input) || (output!=null && !track.setPreferredDevice(output)))
                throw new IOException("audio preference denied");
        } catch (RuntimeException | IOException ex) {
            if (track!=null) track.release();
            source.release();
            throw ex;
        }
        AudioTrack sink=track;
        return new PcmPump(new PcmPump.Capture() {
            @Override public void start() throws IOException {
                source.startRecording();
                if (source.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)
                    throw new IOException("record failed");
            }
            @Override public boolean routed() {
                AudioDeviceInfo in=source.getRoutedDevice();
                return in!=null && in.getId()==inputId;
            }
            @Override public int read(short[] into) {
                return source.read(into,0,into.length,AudioRecord.READ_NON_BLOCKING);
            }
            @Override public void release() { source.release(); }
        }, new PcmPump.Sink() {
            @Override public void start() { sink.play(); }
            @Override public boolean routed() {
                AudioDeviceInfo out=sink.getRoutedDevice();
                // Before the first buffer Android may not have picked a device yet.
                return out==null ? output==null : !isUsb(out);
            }
            @Override public int write(short[] from,int offset,int count) {
                return sink.write(from,offset,count,AudioTrack.WRITE_NON_BLOCKING);
            }
            @Override public void release() { sink.release(); }
        }, android.os.SystemClock::sleep);
    }
    static boolean isUsb(AudioDeviceInfo device) {
        int type=device.getType();
        return type==AudioDeviceInfo.TYPE_USB_DEVICE || type==AudioDeviceInfo.TYPE_USB_ACCESSORY ||
            type==AudioDeviceInfo.TYPE_USB_HEADSET;
    }
    static AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }
}
