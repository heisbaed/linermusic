package com.heisbaed.cinemusic;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
import java.io.File;
import android.media.MediaPlayer;

/** Uses installed speech engines; prefers local voices and never installs voice packs. */
final class DjSpeech {
    private static DjSpeech instance;
    static synchronized DjSpeech get(Context context) { if(instance==null)instance=new DjSpeech(context.getApplicationContext());return instance; }
    static synchronized void stopIfActive() { if(instance!=null)instance.stop(); }
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<Voice> voices=new CopyOnWriteArrayList<>();
    private TextToSpeech tts;
    private volatile boolean ready;
    private String current="";
    private int sequence;
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private DjSpeech(Context context) {
        this.context=context;audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).setOnAudioFocusChangeListener(change->{if(change<0)stop();},main).build();
        main.post(()->initialize(null,attributes));
    }
    private final java.util.Set<String> attempted=new java.util.HashSet<>();
    private final java.util.Map<String,java.util.function.Consumer<Boolean>> completions=new java.util.HashMap<>();
    private void initialize(String engine,AudioAttributes attributes) {
        ready=false;
        TextToSpeech.OnInitListener listener=status->main.post(()->{
            if(tts==null)return;
            attempted.add(engine==null?tts.getDefaultEngine():engine);
            if(status==TextToSpeech.SUCCESS){
                refreshVoices();
                if(!supports("en")&&!supports("sw")){
                    for(TextToSpeech.EngineInfo installed:tts.getEngines())if(!attempted.contains(installed.name)){
                        tts.shutdown();tts=null;initialize(installed.name,attributes);return;
                    }
                }
                ready=true;tts.setAudioAttributes(attributes);tts.setSpeechRate(.98f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    public void onStart(String id){if(!id.startsWith("prepared:"))emit(id,"speaking","");}
                    public void onDone(String id){finish(id,"done","");}
                    public void onError(String id){finish(id,"error","The installed voice could not speak. Choose another language or voice in Android settings.");}
                    public void onStop(String id,boolean interrupted){finish(id,"cancelled","");}
                });
            }else{
                for(TextToSpeech.EngineInfo installed:tts.getEngines())if(!attempted.contains(installed.name)){
                    tts.shutdown();tts=null;initialize(installed.name,attributes);return;
                }
            }
            Events.send(context,"djVoices",info());
        });
        tts=engine==null?new TextToSpeech(context,listener):new TextToSpeech(context,listener,engine);
    }
    private java.util.Locale locale(String language){return "sw".equals(language)?java.util.Locale.forLanguageTag("sw-TZ"):java.util.Locale.US;}
    private boolean supports(String language){
        for(Voice voice:voices)if(language.equals(voice.getLocale().getLanguage()))return true;
        try{return tts!=null&&tts.isLanguageAvailable(locale(language))>=TextToSpeech.LANG_AVAILABLE;}catch(Exception error){return false;}
    }
    private void refreshVoices(){
        if(tts==null)return;
        try{java.util.Set<Voice> available=tts.getVoices();if(available==null)return;
            voices.clear();for(Voice voice:available)if(voice.getFeatures()==null||(!voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)||voice.isNetworkConnectionRequired()))voices.add(voice);
        }catch(Exception unavailable){/* Keep the existing voice information on an engine error. */}
    }
    synchronized JSONObject info(){
        if(ready)refreshVoices();
        JSONArray languages=new JSONArray(),offlineLanguages=new JSONArray();
        boolean english=supports("en"),swahili=supports("sw");
        boolean offlineEnglish=false,offlineSwahili=false;
        for(Voice voice:voices){if("en".equals(voice.getLocale().getLanguage())){english=true;if(!voice.isNetworkConnectionRequired())offlineEnglish=true;}if("sw".equals(voice.getLocale().getLanguage())){swahili=true;if(!voice.isNetworkConnectionRequired())offlineSwahili=true;}}
        if(english)languages.put("en");if(swahili)languages.put("sw");
        if(offlineEnglish)offlineLanguages.put("en");if(offlineSwahili)offlineLanguages.put("sw");
        JSONArray list=new JSONArray();java.util.List<Voice> sorted=new java.util.ArrayList<>(voices);sorted.sort(java.util.Comparator.comparingInt(Voice::getQuality).reversed().thenComparingInt(Voice::getLatency));int count=0;for(Voice v:sorted){if(!("en".equals(v.getLocale().getLanguage())||"sw".equals(v.getLocale().getLanguage())))continue;if(count++>=18)break;list.put(Events.json("name",v.getName(),"language",v.getLocale().getLanguage(),"label",v.getLocale().getDisplayName(),"quality",v.getQuality(),"network",v.isNetworkConnectionRequired()));}
        return Events.json("ready",ready,"languages",languages,"offlineLanguages",offlineLanguages,"voices",list);
    }
    void speak(String id,String text,String language){speak(id,text,language,null);}
    void speak(String id,String text,String language,java.util.function.Consumer<Boolean> completion){
        speak(id,text,language,1,completion);
    }
    void speak(String id,String text,String language,float volume,java.util.function.Consumer<Boolean> completion){
        main.post(()->{stopNow();current=id;int turn=++sequence;if(completion!=null)completions.put(id,completion);speakReady(id,text,language,android.os.SystemClock.elapsedRealtime()+8000,turn,Math.max(.1f,Math.min(1,volume)));});
    }
    private void speakReady(String id,String text,String language,long deadline,int turn,float volume){
        if(turn!=sequence||!id.equals(current))return;
        if(!ready&&android.os.SystemClock.elapsedRealtime()<deadline){main.postDelayed(()->speakReady(id,text,language,deadline,turn,volume),100);return;}
        refreshVoices();Voice selected=selectVoice(language);
        if(!ready||!supports(language)){finish(id,"error","An installed voice is unavailable for this language.");return;}
        if(text==null||text.trim().isEmpty()||text.length()>500){finish(id,"error","The introduction could not be spoken.");return;}
        if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){finish(id,"error","Audio output is busy. Try again.");return;}
        current=id;
        main.postDelayed(()->{if(turn==sequence&&id.equals(current))finish(id,"error","The spoken introduction timed out.");},30000);
        int configured=selected==null?tts.setLanguage(locale(language)):tts.setVoice(selected);
        android.os.Bundle params=new android.os.Bundle();params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,volume);
        if(configured<0||tts.speak(text,TextToSpeech.QUEUE_FLUSH,params,id)==TextToSpeech.ERROR)finish(id,"error","The introduction could not be spoken.");
    }
    void stop(){main.post(this::stopNow);}
    private void stopNow(){stopPrepared();sequence++;String id=current;current="";if(tts!=null)tts.stop();audio.abandonAudioFocusRequest(focus);if(!id.isEmpty())finish(id,"cancelled","");}
    private void finish(String id,String status,String message){if(id.startsWith("prepared:")){main.post(()->finishPreparation(id,status));return;}main.post(()->{if(id.equals(current)){current="";audio.abandonAudioFocusRequest(focus);}emit(id,status,message);java.util.function.Consumer<Boolean> completion=completions.remove(id);if(completion!=null)completion.accept("done".equals(status));});}

    private final java.util.Map<String,File> preparing=new java.util.HashMap<>();
    private final java.util.Map<String,File> preparationTargets=new java.util.HashMap<>();
    private MediaPlayer narration;
    private java.util.function.Consumer<Boolean> narrationDone;
    private String selectedName(String language){return context.getSharedPreferences("cine_dj_voice_prefs",0).getString(AuthStore.read(context).optString("localId")+":"+language,"");}
    void chooseVoice(String language,String name){if(!("en".equals(language)||"sw".equals(language))||name.length()>100)return;context.getSharedPreferences("cine_dj_voice_prefs",0).edit().putString(AuthStore.read(context).optString("localId")+":"+language,name).apply();Events.send(context,"djVoices",info());}
    private static String hash(String text){try{byte[] bytes=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(java.util.Locale.ROOT,"%02x",b));return out.toString();}catch(Exception ignored){return "";}}
    String naturalKey(String text,String language,String name){if(text==null||text.length()>500||!java.util.Arrays.asList("Kore","Aoede","Charon","Puck").contains(name))return "";return hash(AuthStore.read(context).optString("localId")+"|natural:"+name+"|"+language+"|"+text);}
    private String voiceKey(JSONObject song){return voiceKey(song,false);}
    private String voiceKey(JSONObject song,boolean installed){
        if(song==null||song.optString("djIntro").isEmpty())return "";
        String language=song.optString("djLanguage","en"),choice=song.optString("djVoiceName",selectedName(language));
        if(choice.startsWith("natural:")&&!installed)return naturalKey(song.optString("djIntro"),language,choice.substring(8));
        if(choice.startsWith("natural:"))choice="";
        if(!ready)return "";Voice selected=selectVoice(language,choice);
        String voice=selected==null?tts.getDefaultEngine()+language:selected.getName();
        return hash(AuthStore.read(context).optString("localId")+"|"+voice+"|.98|"+song.optString("djIntro"));
    }
    private Voice selectVoice(String language){return selectVoice(language,selectedName(language));}
    private Voice selectVoice(String language,String preference){
        Voice selected=null;
        for(Voice v:voices)if(language.equals(v.getLocale().getLanguage())){
            if(v.getName().equals(preference))return v;
            if(selected==null||voiceScore(v,language)>voiceScore(selected,language))selected=v;
        }return selected;
    }
    private int voiceScore(Voice voice,String language){
        // Installed audio avoids network startup; prefer the requested locale
        // before arbitrary equal-quality voice ordering returned by the engine.
        int score=voice.isNetworkConnectionRequired()?0:10000;
        if(voice.getLocale().equals(locale(language)))score+=2000;
        return score+voice.getQuality()-voice.getLatency()/5;
    }
    private final java.util.Map<String,StringBuilder> cloudParts=new java.util.HashMap<>();
    private final java.util.concurrent.ExecutorService voiceWriter=java.util.concurrent.Executors.newSingleThreadExecutor();
    synchronized void naturalChunk(String key,String part,boolean last){
        if(key==null||!key.matches("[a-f0-9]{64}")||part==null||part.length()>64000)return;
        if(!cloudParts.containsKey(key)&&cloudParts.size()>=2)return;
        StringBuilder body=cloudParts.computeIfAbsent(key,k->new StringBuilder());if(body.length()+part.length()>1500000){cloudParts.remove(key);return;}body.append(part);if(!last)return;cloudParts.remove(key);String encoded=body.toString(),owner=AuthStore.read(context).optString("localId");
        voiceWriter.execute(()->{try{
            byte[] wav=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
            if(wav.length>1100000||wav.length<44||wav[0]!='R'||wav[1]!='I'||wav[2]!='F'||wav[3]!='F'||wav[8]!='W'||wav[9]!='A')throw new IllegalArgumentException();
            if(!owner.equals(AuthStore.read(context).optString("localId")))return;
            File target=voiceFile(key),temp=new File(target.getParentFile(),key+".cloud.part");try(java.io.FileOutputStream out=new java.io.FileOutputStream(temp)){out.write(wav);}java.util.Arrays.fill(wav,(byte)0);if(!temp.renameTo(target))throw new java.io.IOException();
            main.post(()->{pruneVoiceCache();Events.send(context,"djNaturalCached",Events.json("key",key,"ok",true));});
        }catch(Exception unavailable){Events.send(context,"djNaturalCached",Events.json("key",key,"ok",false));}});
    }
    boolean hasNatural(String key){return key!=null&&key.matches("[a-f0-9]{64}")&&voiceFile(key).isFile();}
    void previewNatural(String id,String key,double volume){main.post(()->{
        if(!hasNatural(key)){emit(id,"error","Prepare this voice sample first.");return;}
        stopPrepared();MediaPlayer media=new MediaPlayer();narration=media;
        PlaybackService service=PlaybackService.instance;
        narrationDone=ok->{if(service!=null)service.previewVoiceDuck(false);emit(id,ok?"done":"error",ok?"":"The voice sample could not play.");};
        try{media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());float gain=(float)Math.max(.1,Math.min(1,volume));media.setVolume(gain,gain);media.setOnPreparedListener(v->{if(narration!=media)return;if(service!=null)service.previewVoiceDuck(true);media.start();emit(id,"speaking","");});media.setOnCompletionListener(v->finishNarration(media,true));media.setOnErrorListener((v,w,e)->{finishNarration(media,false);return true;});media.setDataSource(voiceFile(key).getAbsolutePath());media.prepareAsync();main.postDelayed(()->{if(narration==media)finishNarration(media,false);},20000);}catch(Exception unavailable){finishNarration(media,false);}
    });}
    private File voiceFile(String key){File folder=new File(context.getCacheDir(),"cine-dj-narration");folder.mkdirs();return new File(folder,key+".wav");}
    void prepare(JSONObject song){if(song==null||song.optString("djIntro").isEmpty())return;final JSONObject copy;try{copy=new JSONObject(song.toString());}catch(Exception invalid){return;}try{copy.put("__voiceOwner",AuthStore.read(context).optString("localId"));}catch(Exception ignored){}main.post(()->prepareReady(copy,android.os.SystemClock.elapsedRealtime()+8000));}
    private void prepareReady(JSONObject song,long until){
        if(!song.optString("__voiceOwner").equals(AuthStore.read(context).optString("localId")))return;
        boolean natural=song.optString("djVoiceName",selectedName(song.optString("djLanguage","en"))).startsWith("natural:");
        if(natural&&hasNatural(voiceKey(song)))return;
        if(!ready){if(android.os.SystemClock.elapsedRealtime()<until)main.postDelayed(()->prepareReady(song,until),150);return;}
        String key=voiceKey(song,natural);if(key.isEmpty())return;File file=voiceFile(key);String id="prepared:"+key+":"+java.util.UUID.randomUUID();
        if(file.isFile()&&file.length()>44&&!preparationTargets.containsValue(file)){file.setLastModified(System.currentTimeMillis());return;}
        if(preparationTargets.containsValue(file)||preparing.size()>=2)return;
        String language=song.optString("djLanguage","en");Voice voice=selectVoice(language,song.optString("djVoiceName",selectedName(language)));if(voice==null&&!supports(language))return;
        pruneVoiceCache();File temporary=new File(file.getParentFile(),file.getName()+"."+java.util.UUID.randomUUID()+".part");preparing.put(id,temporary);preparationTargets.put(id,file);
        if((voice==null?tts.setLanguage(locale(language)):tts.setVoice(voice))<0||tts.synthesizeToFile(song.optString("djIntro"),new android.os.Bundle(),temporary,id)==TextToSpeech.ERROR){finishPreparation(id,"error");return;}
        main.postDelayed(()->{if(preparing.containsKey(id))finishPreparation(id,"error");},12000);
    }
    private void finishPreparation(String id,String status){File file=preparing.remove(id),target=preparationTargets.remove(id);if(file==null)return;if("done".equals(status)&&file.length()>44&&target!=null){if(!file.renameTo(target))file.delete();}else file.delete();}
    private File preparedFile(JSONObject song){String key=voiceKey(song);if(!key.isEmpty()){File file=voiceFile(key);if(!preparationTargets.containsValue(file)&&file.isFile()&&file.length()>44)return file;}if(song!=null&&song.optString("djVoiceName",selectedName(song.optString("djLanguage","en"))).startsWith("natural:")){key=voiceKey(song,true);if(!key.isEmpty()){File file=voiceFile(key);if(!preparationTargets.containsValue(file)&&file.isFile()&&file.length()>44)return file;}}return null;}
    boolean isPrepared(JSONObject song){return preparedFile(song)!=null;}
    boolean playPrepared(JSONObject song,Runnable started,java.util.function.Consumer<Boolean> completed){
        File file=preparedFile(song);if(file==null)return false;stopPrepared();
        MediaPlayer media=new MediaPlayer();narration=media;narrationDone=completed;
        try{
            media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            float volume=(float)Math.max(.1,Math.min(1,song.optDouble("djVoiceVolume",1)));media.setVolume(volume*.75f,volume*.75f);
            media.setOnPreparedListener(value->{if(narration!=media)return;if(media.getDuration()>18000){finishNarration(media,false);return;}media.start();started.run();});
            media.setOnCompletionListener(value->finishNarration(media,true));media.setOnErrorListener((value,what,extra)->{finishNarration(media,false);return true;});
            media.setDataSource(file.getAbsolutePath());media.prepareAsync();
            main.postDelayed(()->{if(narration==media&&!media.isPlaying())finishNarration(media,false);},700);
            main.postDelayed(()->{if(narration==media)finishNarration(media,false);},20000);
            return true;
        }catch(Exception unavailable){finishNarration(media,false);return false;}
    }
    private void finishNarration(MediaPlayer media,boolean success){if(narration!=media)return;narration=null;java.util.function.Consumer<Boolean> completion=narrationDone;narrationDone=null;try{media.release();}catch(Exception ignored){}if(completion!=null)completion.accept(success);}
    private void stopPrepared(){MediaPlayer media=narration;if(media!=null)finishNarration(media,false);}
    private void pruneVoiceCache(){File[] files=voiceFile("index").getParentFile().listFiles();if(files==null)return;java.util.Arrays.sort(files,java.util.Comparator.comparingLong(File::lastModified));long total=0;for(File f:files)total+=f.length();int left=files.length;for(File f:files){if(left<=24&&total<=6*1024*1024&&System.currentTimeMillis()-f.lastModified()<7L*86400000)continue;if(preparing.containsValue(f))continue;total-=f.length();left--;f.delete();}}
    private void emit(String id,String status,String message){Events.send(context,"djSpeech",Events.json("id",id,"status",status,"message",message));}
}
