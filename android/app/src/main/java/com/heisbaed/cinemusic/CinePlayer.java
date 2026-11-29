package com.heisbaed.cinemusic;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Handler;
import java.io.IOException;
import java.util.Map;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;

/** Keep encrypted local decoding, but use a bounded startup buffer for network audio. */
final class CinePlayer {
    private MediaPlayer local = new MediaPlayer();
    private ExoPlayer stream;
    private MediaDataSource offlineSource;
    private MediaPlayer.OnPreparedListener prepared;
    private MediaPlayer.OnCompletionListener completed;
    private MediaPlayer.OnErrorListener failed;
    private MediaPlayer.OnInfoListener info;
    private MediaPlayer.OnSeekCompleteListener seeked;
    private boolean ready;
    private String failureDetail = "";
    String failureDetail() { return failureDetail; }
    private boolean playWhenReady;
    private volatile float volume = 1f, duck=1f, analysisGain=1f, tempo=1f;
    private volatile boolean audible;
    private volatile long meterPosition,meterAt,meterOrigin;
    float[] outputLevels(){float gain=audible?volume*duck*analysisGain:0;long position=meterPosition+(audible?(long)((android.os.SystemClock.elapsedRealtime()-meterAt)*tempo):0)-meterOrigin;float[] values=tone.levelsAt(position);return new float[]{Math.min(1,values[0]*gain),Math.min(1,values[1]*gain)};}
    private final DjToneProcessor tone=new DjToneProcessor();
    private String analysisUrl="";
    String analysisUrl(){return analysisUrl;}
    void djProcessing(boolean enabled){tone.enabled=enabled;}
    void setBass(float gain){tone.bass=Math.max(0,Math.min(1,gain));}
    void setAnalysisGain(double gain){analysisGain=(float)Math.max(.35,Math.min(1,gain));applyVolume();}
    void setDucking(float gain){duck=Math.max(0,Math.min(1,gain));applyVolume();}
    void setTempo(double rate){tempo=(float)Math.max(.88,Math.min(1.12,Double.isFinite(rate)?rate:1));if(stream!=null)stream.setPlaybackParameters(new PlaybackParameters(tempo,1f));}
    float tempo(){return tempo;}
    private void applyVolume(){float gain=volume*duck*analysisGain;if(stream!=null)stream.setVolume(gain);else if(local!=null)local.setVolume(gain,gain);}

    void setAudioAttributes(AudioAttributes attributes) { if (local != null) local.setAudioAttributes(attributes); }
    void setWakeMode(Context context, int mode) { if (local != null) local.setWakeMode(context, mode); }
    void setOnPreparedListener(MediaPlayer.OnPreparedListener listener) { prepared=listener; if (local != null) local.setOnPreparedListener(listener); }
    void setOnCompletionListener(MediaPlayer.OnCompletionListener listener) { completed=listener; if (local != null) local.setOnCompletionListener(listener); }
    void setOnErrorListener(MediaPlayer.OnErrorListener listener) { failed=listener; if (local != null) local.setOnErrorListener(listener); }
    void setOnInfoListener(MediaPlayer.OnInfoListener listener) { info=listener; if (local != null) local.setOnInfoListener(listener); }
    void setOnSeekCompleteListener(MediaPlayer.OnSeekCompleteListener listener) { seeked=listener; if (local != null) local.setOnSeekCompleteListener(listener); }
    void addOnRoutingChangedListener(AudioRouting.OnRoutingChangedListener listener, Handler handler) { if (local != null) local.addOnRoutingChangedListener(listener,handler); }
    void setDataSource(Context context, MediaDataSource source) throws IOException {
        offlineSource = source;
        DataSource.Factory memory = () -> new BaseDataSource(false) {
            private long position, remaining;
            private Uri uri;
            private boolean opened;
            @Override public long open(DataSpec spec) throws IOException {
                transferInitializing(spec);
                long size = source.getSize();
                if (spec.position < 0 || spec.position > size) throw new IOException("Invalid offline seek");
                position = spec.position;
                remaining = spec.length == C.LENGTH_UNSET ? size - position : Math.min(spec.length, size - position);
                uri = spec.uri; opened = true; transferStarted(spec); return remaining;
            }
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) return 0;
                if (remaining == 0) return C.RESULT_END_OF_INPUT;
                int count = source.readAt(position, buffer, offset, (int)Math.min(length, remaining));
                if (count < 0) return C.RESULT_END_OF_INPUT;
                position += count; remaining -= count; bytesTransferred(count); return count;
            }
            @Override public Uri getUri() { return uri; }
            @Override public void close() { uri = null; if (opened) { opened = false; transferEnded(); } }
        };
        configure(context, Uri.parse("memory://cine/offline"), memory, false);
    }
    void setDataSource(Context context, Uri uri, Map<String,String> headers) throws IOException {
        if (!MainActivity.allowedNetworkUrl(uri.toString()) || uri.getHost()==null || !uri.getHost().endsWith(".googlevideo.com")) throw new IOException("Unsupported audio address");
        analysisUrl=uri.toString();
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0").setDefaultRequestProperties(headers)
            .setConnectTimeoutMs(5000).setReadTimeoutMs(8000).setAllowCrossProtocolRedirects(false);
        configure(context, uri, () -> new BoundedAudioSource(http), true);
    }
    private void configure(Context context, Uri uri, DataSource.Factory factory, boolean network) {
        if (local != null) { local.release(); local=null; }
        stream=new ExoPlayer.Builder(context,new DefaultRenderersFactory(context){
            @Override protected AudioSink buildAudioSink(Context c,boolean floating,boolean platformSpeed){
                return new DefaultAudioSink.Builder(c).setEnableFloatOutput(false).setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessors(new AudioProcessor[]{tone}).build();
            }
        })
            .setLoadControl(new DefaultLoadControl.Builder()
                .setBufferDurationsMs(5000,15000,750,1500)
                .setPrioritizeTimeOverSizeThresholds(true).build()).build();
        stream.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),false);
        stream.setWakeMode(network ? C.WAKE_MODE_NETWORK : C.WAKE_MODE_LOCAL);
        stream.setPlayWhenReady(playWhenReady);
        stream.setVolume(volume*duck*analysisGain);
        stream.setPlaybackParameters(new PlaybackParameters(tempo,1f));
        stream.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean playing){if(stream!=null)meterPosition=stream.getCurrentPosition();meterAt=android.os.SystemClock.elapsedRealtime();audible=playing&&stream!=null;}
            @Override public void onPlaybackStateChanged(int state) {
                if(state==Player.STATE_READY) {
                    if(!ready) { ready=true; if(prepared!=null)prepared.onPrepared(null); }
                    else if(info!=null)info.onInfo(null,MediaPlayer.MEDIA_INFO_BUFFERING_END,0);
                } else if(state==Player.STATE_BUFFERING && ready) {
                    if(info!=null)info.onInfo(null,MediaPlayer.MEDIA_INFO_BUFFERING_START,0);
                } else if(state==Player.STATE_ENDED && completed!=null)completed.onCompletion(null);
            }
            @Override public void onPlayerError(PlaybackException error) {
                failureDetail = "Media3 error " + error.errorCode;
                Throwable cause = error;
                for (int depth = 0; cause != null && depth < 6; depth++, cause = cause.getCause()) {
                    if (cause instanceof DefaultHttpDataSource.InvalidResponseCodeException) {
                        failureDetail += "; HTTP " + ((DefaultHttpDataSource.InvalidResponseCodeException) cause).responseCode;
                        break;
                    }
                }
                if(failed!=null)failed.onError(null,MediaPlayer.MEDIA_ERROR_UNKNOWN,error.errorCode);
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason) {
                if(reason==Player.DISCONTINUITY_REASON_SEEK){meterOrigin=newPosition.positionMs;meterPosition=newPosition.positionMs;meterAt=android.os.SystemClock.elapsedRealtime();if(seeked!=null)seeked.onSeekComplete(null);}
            }
        });
        stream.setMediaSource(new ProgressiveMediaSource.Factory(factory)
            .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(2){
                @Override public long getRetryDelayMsFor(LoadErrorHandlingPolicy.LoadErrorInfo error){
                    if(error.exception instanceof DefaultHttpDataSource.InvalidResponseCodeException){
                        int code=((DefaultHttpDataSource.InvalidResponseCodeException)error.exception).responseCode;
                        // The service must resolve a fresh source; retrying an expired
                        // signed URL inside the loader cannot repair it.
                        if(code==401||code==403||code==404||code==410||code==416)return C.TIME_UNSET;
                    }
                    return error.errorCount>2?C.TIME_UNSET:super.getRetryDelayMsFor(error);
                }
            }).createMediaSource(MediaItem.fromUri(uri)));
    }
    void prepareAsync() { if(stream!=null)stream.prepare(); else local.prepareAsync(); }
    void setPlayWhenReady(boolean value) { playWhenReady=value; if(stream!=null)stream.setPlayWhenReady(value); }
    void start() { playWhenReady=true; if(stream!=null)stream.play(); else local.start(); }
    void pause() { audible=false;playWhenReady=false; if(stream!=null)stream.pause(); else if(local!=null)local.pause(); }
    boolean isPlaying() { return stream!=null?stream.isPlaying():local!=null&&local.isPlaying(); }
    long getCurrentPosition() { long position=stream!=null?stream.getCurrentPosition():local.getCurrentPosition();meterPosition=position;meterAt=android.os.SystemClock.elapsedRealtime();return position; }
    long getBufferedPosition() { return stream!=null?stream.getBufferedPosition():getDuration(); }
    long getDuration() { return stream!=null?Math.max(0,stream.getDuration()):local.getDuration(); }
    int getAudioSessionId() { return stream!=null?stream.getAudioSessionId():local.getAudioSessionId(); }
    AudioDeviceInfo getRoutedDevice() { return local==null?null:local.getRoutedDevice(); }
    void seekTo(long position,int mode) { meterOrigin=position;meterPosition=position;meterAt=android.os.SystemClock.elapsedRealtime();if(stream!=null)stream.seekTo(position); else local.seekTo(position,mode); }
    void setVolume(float left,float right) { volume=Math.max(0f,Math.min(1f,Math.min(left,right))); applyVolume(); }
    void release() { audible=false;if(stream!=null){stream.release();stream=null;} if(local!=null){local.release();local=null;} if(offlineSource!=null){try{offlineSource.close();}catch(IOException ignored){}offlineSource=null;} }
}
