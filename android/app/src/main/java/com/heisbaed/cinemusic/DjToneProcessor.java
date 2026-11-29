package com.heisbaed.cinemusic;

import java.nio.ByteBuffer;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.audio.AudioProcessor;

/** Low-shelf handover and a per-deck peak guard, operating on actual PCM samples. */
final class DjToneProcessor extends BaseAudioProcessor {
    volatile float bass=1, rms=0, peak=0;
    volatile long measuredAt;
    volatile boolean enabled;
    private float smooth=1;private double[] low=new double[2];private double coefficient;
    private int rate=48000,channel,samples,windowSamples;private long totalSamples;
    private double square;private float windowPeak;
    private final long[] times=new long[512];private final float[] levels=new float[512],tops=new float[512];private int next,size;
    synchronized float[] levelsAt(long mediaMs){
        if(size==0){float fade=Math.max(0,1-(android.os.SystemClock.elapsedRealtime()-measuredAt)/400f);return new float[]{rms*fade,peak*fade};}
        for(int i=size-1;i>=0;i--){int at=(next-size+i+times.length)%times.length;long delta=mediaMs-times[at];if(delta>=-55&&delta<=160)return new float[]{levels[at],tops[at]};}
        return new float[]{0,0};
    }
    @Override protected AudioFormat onConfigure(AudioFormat format)throws AudioProcessor.UnhandledAudioFormatException{
        if(format.encoding!=C.ENCODING_PCM_16BIT)throw new AudioProcessor.UnhandledAudioFormatException(format);
        low=new double[format.channelCount];rate=format.sampleRate;windowSamples=Math.max(1,rate*low.length/20);coefficient=1-Math.exp(-2*Math.PI*180/format.sampleRate);return format;
    }
    @Override public void queueInput(ByteBuffer input){ByteBuffer output=replaceOutputBuffer(input.remaining());int count=0;double sum=0;float top=0;
        while(input.remaining()>=2){float sample=input.getShort()/32768f;
            if(enabled){smooth+=(bass-smooth)*.002f;low[channel]+=coefficient*(sample-low[channel]);sample=(float)(sample+low[channel]*(smooth-1));if(Math.abs(sample)>.95f)sample=(float)(Math.signum(sample)*(.95+.049*Math.tanh((Math.abs(sample)-.95)/.049)));}
            sum+=sample*sample;top=Math.max(top,Math.abs(sample));count++;
            square+=sample*sample;windowPeak=Math.max(windowPeak,Math.abs(sample));samples++;totalSamples++;
            if(samples>=windowSamples){synchronized(this){times[next]=totalSamples*1000/(rate*low.length);levels[next]=(float)Math.sqrt(square/samples);tops[next]=windowPeak;next=(next+1)%times.length;size=Math.min(times.length,size+1);}samples=0;square=0;windowPeak=0;}
            output.putShort((short)Math.round(Math.max(-.999,Math.min(.999,sample))*32767));channel=(channel+1)%low.length;
        }rms=count>0?(float)Math.sqrt(sum/count):0;peak=top;measuredAt=android.os.SystemClock.elapsedRealtime();output.flip();
    }
    @Override protected synchronized void onFlush(){java.util.Arrays.fill(low,0);smooth=bass;channel=0;samples=0;totalSamples=0;square=0;windowPeak=0;next=0;size=0;rms=peak=0;}
    @Override protected void onReset(){bass=1;enabled=false;smooth=1;}
}
