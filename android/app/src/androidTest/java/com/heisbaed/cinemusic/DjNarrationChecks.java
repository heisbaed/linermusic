package com.heisbaed.cinemusic;
import android.app.Instrumentation;
import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Exercise cached device narration, including engines without named Voice entries. */
final class DjNarrationChecks {
 static void verify(Instrumentation runner,Context context)throws Exception{
  JSONObject song=new JSONObject().put("id","voice-check").put("djLanguage","en").put("djIntro","Cine music. Your next sound is ready.").put("djVoiceName","");
  AtomicReference<DjSpeech> speech=new AtomicReference<>();AtomicBoolean prepared=new AtomicBoolean(),started=new AtomicBoolean(),finished=new AtomicBoolean(),success=new AtomicBoolean();
  runner.runOnMainSync(()->{speech.set(DjSpeech.get(context));speech.get().prepare(song);});
  long until=SystemClock.elapsedRealtime()+22000;
  while(SystemClock.elapsedRealtime()<until&&!prepared.get()){runner.runOnMainSync(()->prepared.set(speech.get().isPrepared(song)));Thread.sleep(150);}
  if(!prepared.get())throw new AssertionError("Installed speech did not produce a usable cached introduction");
  runner.runOnMainSync(()->{if(!speech.get().playPrepared(song,()->started.set(true),ok->{success.set(ok);finished.set(true);}))finished.set(true);});
  until=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<until&&!finished.get())Thread.sleep(100);
  if(!started.get()||!finished.get()||!success.get())throw new AssertionError("Cached spoken introduction did not start and finish successfully");
 }
}
