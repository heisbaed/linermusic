package com.heisbaed.cinemusic;

import java.lang.reflect.*;
import java.nio.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import org.json.JSONObject;

final class DjNativeChecks {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static void verify()throws Exception{
        PlaybackService service=new PlaybackService();
        Field track=PlaybackService.class.getDeclaredField("track"),deck=PlaybackService.class.getDeclaredField("mixDeck");track.setAccessible(true);deck.setAccessible(true);
        Method assign=PlaybackService.class.getDeclaredMethod("assignDeck",JSONObject.class);assign.setAccessible(true);
        for(int i=0;i<6;i++){JSONObject song=new JSONObject().put("id","song"+i).put("djSession","set");assign.invoke(service,song);check(deck.getInt(service)==i%2,"Physical decks did not alternate");track.set(service,song);assign.invoke(service,new JSONObject(song.toString()));check(deck.getInt(service)==i%2,"A retry reset the deck");}
        SonicAudioProcessor sonic=new SonicAudioProcessor();sonic.setSpeed(120f/124);sonic.setPitch(1);sonic.configure(new AudioProcessor.AudioFormat(24000,1,C.ENCODING_PCM_16BIT));sonic.flush();
        ByteBuffer input=ByteBuffer.allocateDirect(24000*4).order(ByteOrder.nativeOrder());for(int i=0;i<48000;i++)input.putShort((short)(12000*Math.sin(2*Math.PI*440*i/24000)));input.flip();sonic.queueInput(input);sonic.queueEndOfStream();
        int samples=0,crossings=0;short previous=0;while(!sonic.isEnded()){ByteBuffer out=sonic.getOutput().order(ByteOrder.nativeOrder());while(out.remaining()>=2){short value=out.getShort();if(previous<=0&&value>0)crossings++;previous=value;samples++;}}
        check(samples>49000&&samples<50500,"Tempo stretching did not change duration correctly");double hz=crossings*24000d/samples;check(Math.abs(hz-440)<5,"Pitch changed during tempo matching");sonic.reset();
        DjToneProcessor tone=new DjToneProcessor();tone.enabled=true;tone.bass=.2f;tone.configure(new AudioProcessor.AudioFormat(11025,1,C.ENCODING_PCM_16BIT));tone.flush();ByteBuffer bass=ByteBuffer.allocateDirect(22050).order(ByteOrder.nativeOrder());for(int i=0;i<11025;i++)bass.putShort((short)(16000*Math.sin(2*Math.PI*80*i/11025)));bass.flip();tone.queueInput(bass);double square=0;int count=0;ByteBuffer filtered=tone.getOutput();while(filtered.remaining()>=2){double v=filtered.getShort()/32768d;square+=v*v;count++;}check(Math.sqrt(square/count)<.24,"Bass handover did not attenuate low frequencies");tone.reset();
        CinePlayer player=new CinePlayer();try{
            Field processor=CinePlayer.class.getDeclaredField("tone"),audible=CinePlayer.class.getDeclaredField("audible");processor.setAccessible(true);audible.setAccessible(true);DjToneProcessor meter=(DjToneProcessor)processor.get(player);meter.rms=.5f;meter.peak=.8f;meter.measuredAt=android.os.SystemClock.elapsedRealtime();audible.setBoolean(player,true);player.setVolume(.5f,.5f);player.setDucking(.22f);float[] levels=player.outputLevels();check(Math.abs(levels[0]-.055)<.001,"Meter ignores speech ducking");audible.setBoolean(player,false);check(player.outputLevels()[0]==0,"Paused deck meter is nonzero");
        }finally{player.release();}
    }
}

