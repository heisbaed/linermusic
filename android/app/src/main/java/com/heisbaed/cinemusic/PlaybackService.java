package com.heisbaed.cinemusic;

import android.app.*;
import android.content.*;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.*;
import android.media.audiofx.Equalizer;
import android.media.session.*;
import android.os.*;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class PlaybackService extends android.service.media.MediaBrowserService {
    static synchronized Intent intent(Context context){
        android.content.SharedPreferences settings=context.getSharedPreferences("cine_internal",MODE_PRIVATE);
        String token=settings.getString("media_start","");
        if(token.isEmpty()){token=java.util.UUID.randomUUID().toString();settings.edit().putString("media_start",token).commit();}
        return new Intent(context,PlaybackService.class).putExtra("cine_media_start",token);
    }
    private boolean internalStart(Intent intent){
        String expected=getSharedPreferences("cine_internal",MODE_PRIVATE).getString("media_start","");
        return !expected.isEmpty()&&expected.equals(intent.getStringExtra("cine_media_start"));
    }
    static JSONObject systemState(){
        PlaybackService service=instance;
        return service==null||service.surfaceState==null?Events.json("status","idle"):service.surfaceState;
    }
    static volatile PlaybackService instance;
    static final int PREVIOUS_RESTART_MS = 3000;
    private volatile String snapshotJson = idleSnapshot().toString();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final ExecutorService lookaheadLoader = Executors.newSingleThreadExecutor();
    private Future<?> lookaheadTask;
    private volatile int lookaheadEpoch;
    private final AtomicReference<HttpURLConnection> lookaheadConnection = new AtomicReference<>();
    private final AtomicReference<HttpURLConnection> resolvingConnection = new AtomicReference<>();
    private Future<?> loadTask;
    private AudioDeviceCallback audioDeviceCallback;
    private boolean resumeAfterBluetoothDisconnect;
    private long lastRoutePauseAt;
    private volatile CinePlayer player;
    private long loadStartedAt;
    private long sourceResolvedMs;
    private long preparedMs;
    private Equalizer equalizer;
    private boolean equalizerEnabled;
    private int[] equalizerBands = new int[]{0,0,0,0,0};
    private JSONObject equalizerInfo = Events.json("ready", false, "available", false);
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private JSONObject track;
    private String status = "idle";
    private String error = "";
    private int recoveryAttempts;
    private PlaybackFailure recoveryFailure;
    private int unavailableSkips;
    private long healthySince;
    private long nextAnalysisCheck;
    private final Set<String> skippedUnavailable=new HashSet<>();
    private boolean tv;
    private long lastTvPosition;
    private Runnable tvRetry;
    private Runnable tvStall;
    private Bitmap artwork;
    private String artworkAddress = "";
    private String metadataKey = "";
    private long lastWidgetUpdate;
    private String lastWidgetState = "";
    private float crossfadeDuration = 0; // in seconds, 0 = disabled
    private boolean crossfadeEnabled = false;
    private boolean gaplessEnabled = true;
    private String audioQuality = "auto";
    private CinePlayer preloadPlayer;
    private JSONObject preloadTrack;
    private boolean preloadReady;
    private boolean waitingForPreload;
    private boolean preloadTried;
    private int preloadFailures;
    private long preloadRetryAt;
    private int preloadEpoch;
    private Future<?> preloadTask;
    private final AtomicReference<HttpURLConnection> preloadResolvingConnection = new AtomicReference<>();
    private long preloadStartedAt;
    private long preloadSourceResolvedMs;
    private long preloadPreparedMs;
    private MemoryAudio preloadMemory;
    private volatile CinePlayer fadingOut;
    private Runnable crossfadeRunnable;
    private float defaultCrossfadeDuration;
    private JSONObject mixingFrom;
    private float mixProgress;
    private MixTimeline mixTimeline;
    private boolean manualMixStart;
    private volatile int mixDeck;
    private DjAnalysis djAnalysis;
    private DjMixPlan plannedMix;
    private Runnable plannedHandover,tempoRestore,voiceEnvelope;
    private boolean djVoiceAudible;
    private String narrationAttemptKey="";
    private float speechDuckGain=1;
    private String mixSync="crossfade";
    private void assignDeck(JSONObject next){
        if(track==null)mixDeck=next.has("djDeck")?Math.max(0,Math.min(1,next.optInt("djDeck"))):0;
        else if(!track.optString("id").equals(next.optString("id")))mixDeck=1-mixDeck;
        try{next.put("djDeck",mixDeck);}catch(Exception ignored){}
    }
    private boolean djOption(String key){return track!=null&&(!track.optString("djSession").isEmpty()||!track.optString("mixSession").isEmpty())&&track.optBoolean(key,true);}
    void lyricWindows(String id,JSONArray windows){
        if(windows==null||windows.length()>150)return;JSONArray valid=new JSONArray();long previous=-1;
        for(int i=0;i<windows.length();i++){JSONArray pair=windows.optJSONArray(i);if(pair==null||pair.length()!=2)return;long from=pair.optLong(0,-1),to=pair.optLong(1,-1);if(from<0||from<previous||to<=from||to>14400000)return;valid.put(new JSONArray().put(from).put(to));previous=from;}
        try{if(track!=null&&id.equals(track.optString("id")))track.put("djVocalWindows",valid);if(preloadTrack!=null&&id.equals(preloadTrack.optString("id")))preloadTrack.put("djVocalWindows",valid);for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item!=null&&id.equals(item.optString("id")))item.put("djVocalWindows",valid);}}catch(Exception ignored){}
        prepareMixPlan();publish();
    }
    private void arrangeMeasuredUpcoming(){
        if(!djOption("djHarmonic")||djAnalysis==null||shuffle||track==null||track.optString("djSession").isEmpty())return;
        int at=-1;for(int i=0;i<queue.length();i++)if(track.optString("id").equals(queue.optJSONObject(i)==null?"":queue.optJSONObject(i).optString("id"))){at=i;break;}
        if(at<0||at+2>=queue.length())return;DjAnalysis.Recording current=djAnalysis.get(analysisKey(track));if(current==null)return;
        int best=at+1;double score=-999;
        for(int i=at+1;i<Math.min(queue.length(),at+4);i++){JSONObject song=queue.optJSONObject(i);if(song==null||!track.optString("djSession").equals(song.optString("djSession"))||song.optBoolean("queuePinned"))continue;DjAnalysis.Recording r=djAnalysis.get(analysisKey(song));if(r==null)continue;
            double value=DjSignal.compatibleKey(current.tail,r.head)?2:0;double ratio=Math.abs(Math.log(Math.max(1,current.tail.bpm)/Math.max(1,r.head.bpm)));value-=ratio;
            String journey=track.optString("djJourney","hold");double delta=r.head.energy-current.tail.energy;value-=Math.abs(delta-("build".equals(journey)?.08:"wind-down".equals(journey)?-.08:0));
            if(value>score){score=value;best=i;}
        }
        if(best!=at+1&&queue.optJSONObject(at+1)!=null&&!queue.optJSONObject(at+1).optBoolean("queuePinned")){Object chosen=queue.opt(best);try{for(int i=best;i>at+1;i--)queue.put(i,queue.opt(i-1));queue.put(at+1,chosen);}catch(Exception ignored){}}
    }
    private String analysisKey(JSONObject song){if(song==null)return "";String source=song.optString("playbackSourceId");return source.matches("[a-zA-Z0-9_-]{11}")?source:song.optString("id");}
    private void analyseDecks(){
        if(track==null||!crossfadeEnabled&&!djOption("djAutoTempo")&&!djOption("djHarmonic")&&!djOption("djLevel"))return;
        if(djAnalysis==null)djAnalysis=new DjAnalysis(this);
        djAnalysis.retain(analysisKey(track),analysisKey(preloadTrack));
        if(player!=null)djAnalysis.request(analysisKey(track),track.optString("id"),player.analysisUrl(),track.optLong("durationMs"),()->{applyMeasuredLevel();prepareMixPlan();publish();});
        if(preloadPlayer!=null&&preloadTrack!=null)djAnalysis.request(analysisKey(preloadTrack),preloadTrack.optString("id"),preloadPlayer.analysisUrl(),preloadTrack.optLong("durationMs"),()->{prepareMixPlan();publish();});
        applyMeasuredLevel();prepareMixPlan();
    }
    private void applyMeasuredLevel(){if(player==null||track==null)return;DjAnalysis.Recording r=djAnalysis==null?null:djAnalysis.get(analysisKey(track));player.setAnalysisGain(djOption("djLevel")&&r!=null?DjSignal.gain(r.head):1);}
    private void prepareMixPlan(){
        if(plannedHandover!=null){handler.removeCallbacks(plannedHandover);plannedHandover=null;}
        plannedMix=null;if(track==null||player==null||preloadTrack==null||preloadPlayer==null||!preloadReady||fadingOut!=null)return;
        DjAnalysis.Recording a=djAnalysis==null?null:djAnalysis.get(analysisKey(track)),b=djAnalysis==null?null:djAnalysis.get(analysisKey(preloadTrack));
        if(b!=null&&transitionSeconds(track,preloadTrack)>0){
            double cue=0;
            if(b.head.entryConfidence>=.72&&(djOption("djPhrase")||preloadTrack.optBoolean("videoSource")))cue=b.head.entryMs;
            else if(b.head.leadingSilenceMs>=700)cue=b.head.leadingSilenceMs;
            if(cue>=700&&cue<=30000&&preloadPlayer.getCurrentPosition()<cue-45){final CinePlayer expected=preloadPlayer;preloadReady=false;expected.setOnSeekCompleteListener(ignored->{if(preloadPlayer==expected){preloadReady=true;prepareMixPlan();publish();}});expected.seekTo((long)cue,MediaPlayer.SEEK_CLOSEST);return;}
        }
        if(!djOption("djAutoTempo"))return;
        if(a==null||b==null)return;
        DjMixPlan plan=DjMixPlan.create(a.tail,b.head,player.tempo(),audibleEnd(track,player.getDuration()),transitionSeconds(track,preloadTrack),track.optDouble("djTempoLimit",.08),djOption("djPhrase"));
        if(!plan.matched)return;
        plannedMix=plan;
        if(Math.abs(preloadPlayer.getCurrentPosition()-plan.cueMs)>45){
            final CinePlayer expected=preloadPlayer;preloadReady=false;
            expected.setOnSeekCompleteListener(ignored->{if(preloadPlayer==expected){preloadReady=true;publish();}});
            expected.seekTo((long)plan.cueMs,MediaPlayer.SEEK_CLOSEST);
        }
    }
    private boolean vocalAt(JSONObject song,long start,long end){JSONArray intervals=song==null?null:song.optJSONArray("djVocalWindows");if(intervals==null)return false;for(int i=0;i<intervals.length();i++){JSONArray v=intervals.optJSONArray(i);if(v!=null&&v.optLong(0)<end&&v.optLong(1)>start)return true;}return false;}
    private void restoreNaturalTempo(){
        if(tempoRestore!=null)handler.removeCallbacks(tempoRestore);
        final CinePlayer media=player;if(media==null||Math.abs(media.tempo()-1)<.0005)return;
        final float from=media.tempo();final long[] clock={SystemClock.elapsedRealtime(),0};
        tempoRestore=new Runnable(){public void run(){if(player!=media)return;long now=SystemClock.elapsedRealtime();if(media.isPlaying())clock[1]+=Math.max(0,now-clock[0]);clock[0]=now;double t=Math.min(1,clock[1]/6000d),ease=t*t*(3-2*t);media.setTempo(from+(1-from)*ease);if(t<1)handler.postDelayed(this,100);else{tempoRestore=null;mixSync="crossfade";publish();}}};handler.post(tempoRestore);
    }
    void previewVoiceDuck(boolean speaking){voiceDuck(speaking?.22f:1f);}
    private void voiceDuck(float target){
        if(voiceEnvelope!=null)handler.removeCallbacks(voiceEnvelope);final CinePlayer media=player;final long began=SystemClock.elapsedRealtime();
        final float from=speechDuckGain;
        voiceEnvelope=new Runnable(){public void run(){if(media==null||player!=media)return;float t=Math.min(1,(SystemClock.elapsedRealtime()-began)/180f);speechDuckGain=from+(target-from)*t;media.setDucking(speechDuckGain);if(fadingOut!=null)fadingOut.setDucking(speechDuckGain);if(t<1)handler.postDelayed(this,20);else voiceEnvelope=null;}};handler.post(voiceEnvelope);
    }

    String djLevels(){float[] active=player==null?new float[]{0,0}:player.outputLevels(),old=fadingOut==null?new float[]{0,0}:fadingOut.outputLevels();return Events.json("available",player!=null,"a",mixDeck==0?active[0]:old[0],"b",mixDeck==1?active[0]:old[0],"peakA",mixDeck==0?active[1]:old[1],"peakB",mixDeck==1?active[1]:old[1]).toString();}
    private JSONObject analysisFeedback(){
        DjAnalysis.Recording a=djAnalysis==null||track==null?null:djAnalysis.get(analysisKey(track));
        DjAnalysis.Recording b=djAnalysis==null||preloadTrack==null?null:djAnalysis.get(analysisKey(preloadTrack));
        return Events.json("current",a==null?JSONObject.NULL:DjAnalysis.json(a.head),"next",b==null?JSONObject.NULL:DjAnalysis.json(b.head),"sync",mixSync,"lyricsGuided",track!=null&&track.has("djVocalWindows"));
    }
    private void configureTrackMix(JSONObject song) {
        float seconds=defaultCrossfadeDuration;
        if(!song.optString("djSession").isEmpty())seconds=(float)song.optDouble("djCrossfadeSeconds",4);
        else if(!song.optString("mixSession").isEmpty())seconds=(float)song.optDouble("mixSeconds",4);
        setCrossfade(seconds>0,seconds);
    }
    private float transitionSeconds(JSONObject outgoing,JSONObject incoming) {
        float seconds=crossfadeDuration;
        if(outgoing!=null&&incoming!=null&&incoming.optString("id").equals(outgoing.optString("mixNextId")))seconds=(float)outgoing.optDouble("mixNextSeconds",seconds);
        return Math.max(0,Math.min(20,seconds));
    }
    private long audibleEnd(JSONObject song,long duration){
        DjAnalysis.Recording r=djAnalysis==null||song==null?null:djAnalysis.get(analysisKey(song));
        if(r!=null&&Math.abs(r.duration-duration)<2000&&r.tail.trailingSilenceMs>=500)return Math.max(1000,duration-(long)r.tail.trailingSilenceMs);
        return duration;
    }
    private String transitionStyle(JSONObject outgoing,JSONObject incoming) {
        if(outgoing==null)return "linear";
        if(incoming!=null&&incoming.optString("id").equals(outgoing.optString("mixNextId")))return MixEnvelope.style(outgoing.optString("mixNextStyle"));
        return !outgoing.optString("djSession").isEmpty()?MixEnvelope.style(outgoing.optString("djMixStyle")):!outgoing.optString("mixSession").isEmpty()?MixEnvelope.style(outgoing.optString("mixStyle")):"linear";
    }

    private void setCrossfade(boolean enabled, float durationSeconds) {
        crossfadeEnabled = enabled;
        crossfadeDuration = Math.max(0, Math.min(20, durationSeconds));
        if (!enabled) cancelCrossfade();
        publish();
    }
    private void setGapless(boolean enabled) {
        gaplessEnabled = enabled;
        publish();
    }
    private void setAudioQuality(String quality) {
        String selected = normalizeQuality(quality);
        if (selected.equals(audioQuality)) return;
        audioQuality = selected;
        cancelPreload();
        preloadTried = false;
        preloadFailures = 0; preloadRetryAt = 0;
        publish();
    }
    private static String normalizeQuality(String quality) {
        return "low".equals(quality) || "normal".equals(quality) || "high".equals(quality) ? quality : "auto";
    }
    private boolean prepared;
    private boolean playWhenReady;
    private boolean djIntroPending;
    private final java.util.Set<String> djSpoken=new java.util.LinkedHashSet<>();
    private boolean needsDjIntro(JSONObject song){return song!=null&&song.optBoolean("djVoice",true)&&!song.optString("djIntro").isEmpty()&&!song.optString("djNarrationId").isEmpty()&&!djSpoken.contains(song.optString("djNarrationId"));}
    private void beginDjIntro(int epoch){
        if(epoch!=generation||!playWhenReady||!prepared||!needsDjIntro(track)){djIntroPending=false;return;}
        final String key=track.optString("djNarrationId");if(key.equals(narrationAttemptKey))return;narrationAttemptKey=key;final long until=SystemClock.elapsedRealtime()+20000;
        DjSpeech speech=DjSpeech.get(this);speech.prepare(track);
        // Music is already playing. A late/unavailable introduction is skipped, never awaited in silence.
        Runnable attempt=new Runnable(){public void run(){
            if(epoch!=generation||!playWhenReady||track==null||!key.equals(track.optString("djNarrationId")))return;
            if(!speech.isPrepared(track)&&SystemClock.elapsedRealtime()<until){speech.prepare(track);handler.postDelayed(this,250);return;}
            narrationAttemptKey="";if(!needsDjIntro(track))return;
            djSpoken.add(key);while(djSpoken.size()>32)djSpoken.remove(djSpoken.iterator().next());
            djIntroPending=false;
            if(!speech.isPrepared(track)){Events.send(PlaybackService.this,"djNarration",Events.json("error","This voice is not ready on the playback device. Choose an installed voice in DJ settings."));publish();return;}
            djIntroPending=true;
            boolean accepted=speech.playPrepared(track,()->{if(epoch!=generation)return;djVoiceAudible=true;voiceDuck(djOption("djVocalSafe")&&vocalAt(track,player.getCurrentPosition(),player.getCurrentPosition()+4000)?.16f:.22f);publish();updateNotification();},success->{
                if(epoch!=generation)return;djIntroPending=false;djVoiceAudible=false;voiceDuck(1);publish();updateNotification();
            });
            if(!accepted){djIntroPending=false;djVoiceAudible=false;voiceDuck(1);publish();}
        }};handler.post(attempt);
    }
    private boolean resumeOnFocus;
    private volatile int generation;
    private JSONArray queue = new JSONArray();
    private boolean shuffle;
    private String repeat = "off";
    private final java.util.Set<String> shufflePlayed = new java.util.HashSet<>();
    private long sleepDeadline;
    private long sleepAtElapsed;
    private String sleepTrackId;
    private Runnable sleepFade;
    private static final long SLEEP_FADE_MS = 3000;
    private final Runnable sleep = () -> {
        clearSleepTimer();
        beginSleepFade();
    };
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            boolean bluetooth = isBluetoothOutput();
            if (isAudible()) {
                commandLocal("pause", 0);
                lastRoutePauseAt = SystemClock.elapsedRealtime();
                resumeAfterBluetoothDisconnect = bluetooth;
            }
        }
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (sleepAtElapsed > 0 && SystemClock.elapsedRealtime() >= sleepAtElapsed) sleep.run();
            else if (prepared) { if(isPlaying()&&needsDjIntro(track)&&!djIntroPending)beginDjIntro(generation);if(isPlaying()&&SystemClock.elapsedRealtime()-healthySince>10000)unavailableSkips=0;maybePreloadNext(); maybeStartCrossfade();if(SystemClock.elapsedRealtime()>nextAnalysisCheck){nextAnalysisCheck=SystemClock.elapsedRealtime()+15000;analyseDecks();} publish(); }
            handler.postDelayed(this, 750);
        }
    };

    @Override public void onCreate() {
        super.onCreate(); instance = this;
        UiModeManager mode = (UiModeManager) getSystemService(UI_MODE_SERVICE);
        tv = "tv".equals(BuildConfig.CINE_PLATFORM);
        android.content.SharedPreferences audioPreferences = getSharedPreferences("cine_audio", MODE_PRIVATE);
        equalizerEnabled = audioPreferences.getBoolean("eq_enabled", false);
        try { JSONArray storedBands = new JSONArray(audioPreferences.getString("eq_bands", "[0,0,0,0,0]")); for (int i = 0; i < 5 && i < storedBands.length(); i++) equalizerBands[i] = Math.max(-12, Math.min(12, storedBands.getInt(i))); } catch (Exception ignored) {}
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(change -> {
                if (change == AudioManager.AUDIOFOCUS_LOSS) { 
                    resumeOnFocus = false; 
                    commandLocal("pause", 0); 
                }
                else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    DjSpeech.stopIfActive();djIntroPending=false;djVoiceAudible=false;speechDuckGain=1;if(player!=null)player.setDucking(1);
                    resumeOnFocus = isPlaying(); playWhenReady = false;
                    if (prepared && player != null) player.pause();
                    status = "paused"; publish(); updateNotification();
                }
                else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && player != null) player.setVolume(.2f, .2f);
                else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                    if (player != null) player.setVolume(1, 1);
                    if (resumeOnFocus) { resumeOnFocus = false; commandLocal("resume", 0); }
                }
            }).build();
        session = new MediaSession(this, "Cine music");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { command("resume", 0); }
            @Override public void onPause() { command("pause", 0); }
            @Override public void onStop() { command("stop", 0); }
            @Override public void onSkipToNext() { command("next", 0); }
            @Override public void onSkipToPrevious() { command("previous", 0); }
            @Override public void onSeekTo(long position) { command("seek", position); }
            @Override public void onPlayFromMediaId(String id, Bundle extras) { playMediaId(id); }
            @Override public void onSkipToQueueItem(long id) {
                JSONArray items=surfaceState==null?queue:surfaceState.optJSONArray("queue");
                JSONObject song=items==null?null:items.optJSONObject((int)id);
                if(id>=0&&id<Integer.MAX_VALUE&&song!=null)playMediaId(song.optString("id"));
            }
        });
        session.setActive(false);
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        setSessionToken(session.getSessionToken());
        session.setSessionActivity(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("openPlayer", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        NotificationManager notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        notifications.createNotificationChannel(new NotificationChannel("playback", "Music playback", NotificationManager.IMPORTANCE_LOW));
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(noisy, filter);
        
        audioDeviceCallback = new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                if (!containsBluetoothOutput(addedDevices) || !resumeAfterBluetoothDisconnect) return;
                handler.postDelayed(() -> {
                    if (!resumeAfterBluetoothDisconnect || !prepared || track == null || isPlaying()) return;
                    resumeAfterBluetoothDisconnect = false;
                    commandLocal("resume", 0);
                }, 500);
            }

            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                if (!containsBluetoothOutput(removedDevices)) return;
                boolean recentRoutePause = lastRoutePauseAt > 0 && SystemClock.elapsedRealtime() - lastRoutePauseAt < 2000;
                if (!isAudible() && !recentRoutePause) return;
                commandLocal("pause", 0);
                resumeAfterBluetoothDisconnect = true;
            }
        };
        audio.registerAudioDeviceCallback(audioDeviceCallback, handler);
        
        handler.post(tick);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { 
            // Don't stop service - keep playing in background
            return START_STICKY; 
        }
        if(!internalStart(intent)){if(track==null)stopSelf(startId);return START_NOT_STICKY;}
        if ("remote".equals(intent.getAction())) {
            try { present(new JSONObject(CineConnect.get(this).snapshot())); startForeground(1, notification()); } catch (Exception ignored) {}
            return START_NOT_STICKY;
        }
        if ("play".equals(intent.getAction())) {
            startForeground(1, notification());
            try {
                if (intent.getBooleanExtra("connectLocal", false)) playLocal(new JSONObject(intent.getStringExtra("track")));
                else CineConnect.get(this).play(intent.getStringExtra("track"));
            } catch (Exception error) { fail("Could not load this track"); }
        } else if ("resume".equals(intent.getAction())) {
            command("resume", 0);
        } else if ("pause".equals(intent.getAction())) {
            command("pause", 0);
        } else if ("stop".equals(intent.getAction())) {
            command("stop", 0);
        } else {
            command(intent.getAction(), intent.getLongExtra("position", 0));
        }
        return START_STICKY;
    }
    void playLocal(JSONObject data) throws Exception {
        recoveryAttempts = 0;unavailableSkips=0;skippedUnavailable.clear();
        boolean paused = data.optBoolean("connectPaused");
        data.remove("connectPaused");
        if (data.has("quality")) setAudioQuality(data.optString("quality", "auto"));
        if (data.has("gapless")) setGapless(data.optBoolean("gapless", true));
        if (data.has("crossfadeSeconds")) defaultCrossfadeDuration=(float)Math.max(0,Math.min(20,data.optDouble("crossfadeSeconds")));
        if (data.has("queue")) setQueue(data.optJSONArray("queue"), data.optBoolean("shuffle"), data.optString("repeat", "off"));
        data.remove("queue"); data.remove("shuffle"); data.remove("repeat"); data.remove("quality"); data.remove("gapless"); data.remove("crossfadeSeconds");
        load(data);
        if (paused) playWhenReady = false;
    }

    private void load(JSONObject next) throws Exception {
        assignDeck(next);
        configureTrackMix(next);
        if(!next.optString("djSession").isEmpty()||!next.optString("mixSession").isEmpty())setGapless(true);
        cancelTvRecovery();
        if (!next.optBoolean("playbackRetry")) { recoveryAttempts = 0; recoveryFailure = null; }
        next.remove("playbackRetry"); next.remove("tvRetry");
        cancelSleepFade();
        cancelCrossfade();
        cancelPreload();
        preloadTried = false;
        preloadFailures = 0; preloadRetryAt = 0;
        resumeAfterBluetoothDisconnect = false; lastRoutePauseAt = 0;
        if (sleepTrackId != null && !sleepTrackId.equals(next.optString("id"))) clearSleepTimer();
        track = next; error = ""; status = "loading"; prepared = false; playWhenReady = true; generation++;
        DjSpeech.stopIfActive();narrationAttemptKey="";speechDuckGain=1;djVoiceAudible=false;djIntroPending=false;DjSpeech.get(this).prepare(next);
        final long resumePosition = Math.max(0, next.optLong("startPositionMs"));
        if(resumePosition>5000)djSpoken.add(next.optString("djNarrationId"));
        lastTvPosition = resumePosition;
        next.remove("startPositionMs");
        OfflineVault vault = new OfflineVault(this);
        boolean savedAudio = vault.hasEntry(next.optString("id")) || next.optBoolean("offline") || next.optLong("downloadBytes") > 0;
        if (savedAudio) next.put("offline", true);
        loadArtwork(next);
        loadStartedAt = SystemClock.elapsedRealtime(); sourceResolvedMs = 0; preparedMs = 0;
        cancelLoad();
        final int epoch = generation;
        releaseEqualizer();
        if (player != null) { player.release(); player = null; }
        CinePlayer media = new CinePlayer(); player = media;media.djProcessing(!next.optString("djSession").isEmpty()||!next.optString("mixSession").isEmpty());
        media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        media.setOnPreparedListener(value -> {
            if (epoch != generation) return;
            preparedMs = SystemClock.elapsedRealtime() - loadStartedAt;
            prepared = true; status = "paused";healthySince=SystemClock.elapsedRealtime();
            if (tvStall != null) handler.removeCallbacks(tvStall);
            if (resumePosition > 0) media.seekTo(Math.min(resumePosition, Math.max(0, media.getDuration() - 1000)), MediaPlayer.SEEK_CLOSEST);
            applyEqualizer();
            if (playWhenReady) { commandLocal("resume", 0); if(needsDjIntro(track))beginDjIntro(epoch); } else { publish(); updateNotification(); }
            handler.postDelayed(()->{if(epoch==generation)analyseDecks();},3000);
        });
        bindActiveCallbacks(media, epoch);
        watchTvBuffer(epoch, 38_000);
        publish(); updateNotification();

        if (new OfflineVault(this).contains(next.getString("id"))) {
            next.put("offline", true);
            String id = next.getString("id");
            loadTask = loader.submit(() -> {
                try {
                    byte[] bytes = new OfflineVault(this).open(id);
                    handler.post(() -> {
                        if (epoch != generation) { Arrays.fill(bytes, (byte)0); return; }
                        try { media.setDataSource(this, new MemoryAudio(bytes)); media.prepareAsync(); }
                        catch (Exception error) { Arrays.fill(bytes, (byte)0); fail("This saved song could not be opened locally. The download has been kept."); }
                    });
                } catch (Exception error) { handler.post(() -> { if (epoch == generation) fail("This saved song could not be opened locally. The download has been kept."); }); }
            });
        } else {
            if (savedAudio) { fail("This saved song could not be opened locally. Your download has been kept; no mobile data was used to replace it."); return; }
            next.put("offline", false);
            loadTask = loader.submit(() -> {
                try {
                    String url = next.optString("url");
                    if (url.isEmpty()) url = StreamResolver.resolveTrack(next, recoveryAttempts > 0 ? "low" : audioQuality, () -> epoch != generation || Thread.currentThread().isInterrupted(), connection -> {
                        resolvingConnection.set(connection);
                        if (epoch != generation || Thread.currentThread().isInterrupted()) {
                            if (resolvingConnection.compareAndSet(connection, null)) connection.disconnect();
                        }
                    });
                    if (!MainActivity.allowedNetworkUrl(url) || !new java.net.URL(url).getHost().endsWith(".googlevideo.com")) throw new IOException("Unsupported audio address");
                    final String resolved = url;final String sourceId=StreamResolver.resolvedId(next.optString("id"),recoveryAttempts>0?"low":audioQuality);
                    handler.post(() -> {
                        if (epoch != generation) return;
                        sourceResolvedMs = SystemClock.elapsedRealtime() - loadStartedAt;
                        try {
                            Map<String, String> headers = new HashMap<>(); headers.put("User-Agent", "Mozilla/5.0"); headers.put("Referer", "https://music.youtube.com/");
                            next.put("playbackSourceId",sourceId);media.setDataSource(this, android.net.Uri.parse(resolved), headers); media.prepareAsync();
                            watchTvBuffer(epoch, 15_000);
                        } catch (Exception error) { recoverStream(error); }
                    });
                } catch (Exception error) { handler.post(() -> { if (epoch == generation) recoverStream(error); }); }
                finally { HttpURLConnection connection = resolvingConnection.getAndSet(null); if (connection != null) connection.disconnect(); }
            });
        }
    }
    private void bindActiveCallbacks(CinePlayer media, int epoch) {
        media.setOnCompletionListener(value -> { if (epoch == generation) completeCurrent(); });
        media.setOnSeekCompleteListener(value -> { if (epoch == generation) publish(); });
        media.addOnRoutingChangedListener(router -> { if (epoch == generation) publish(); }, handler);
        media.setOnErrorListener((value, what, extra) -> { if (epoch == generation) { recoverStream(new IOException(media.failureDetail().isEmpty() ? "Audio decoder error " + what + "/" + extra : media.failureDetail())); } return true; });
        media.setOnInfoListener((value, what, extra) -> {
            if (epoch != generation) return false;
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) { status = playWhenReady ? "loading" : "paused"; if (playWhenReady) watchTvBuffer(epoch, 15_000); publish(); }
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) { if (tvStall != null) handler.removeCallbacks(tvStall); status = isPlaying() ? "playing" : "paused"; publish(); }
            return false;
        });
    }
    private void completeCurrent() {
        if (sleepTrackId != null || (sleepDeadline > 0 && sleepDeadline != Long.MAX_VALUE && SystemClock.elapsedRealtime() >= sleepAtElapsed)) {
            clearSleepTimer();
            status = "paused"; playWhenReady = false; publish(); updateNotification();
            return;
        }
        if (preloadReady && preloadPlayer != null && preloadTrack != null) { transitionToPreloaded(false); return; }
        if(preloadPlayer!=null&&preloadTrack!=null){waitingForPreload=true;status="loading";publish();updateNotification();return;}
        status = "ended"; playWhenReady = false; publish(); updateNotification();
        advance(1, true);
    }
    private void maybePreloadNext() {
        if (preloadPlayer != null || preloadTried || preloadFailures >= 2 || SystemClock.elapsedRealtime() < preloadRetryAt || !prepared || player == null || track == null || !isPlaying()) return;
        if (sleepTrackId != null) return;
        long duration = 0, position = 0;
        try { duration = player.getDuration(); position = player.getCurrentPosition(); } catch (Exception ignored) {}
        if (duration > 0) {
            // Preparation is independent of Gapless/Crossfade. Let the active
            // stream settle first and retain its buffer before warming one next item.
            if (position < 1000 && duration - position > 20000) return;
            if (duration - position > Math.max(45000,(long)(crossfadeDuration*1000)+25000) && player.getBufferedPosition() - position < 3000) return;
        }
        arrangeMeasuredUpcoming();
        JSONObject candidate;
        try { candidate = nextTrack(1, true); } catch (Exception error) { candidate = null; }
        if (candidate == null) return;
        if (track.optBoolean("offline") && !new OfflineVault(this).contains(candidate.optString("id"))) return;
        if(candidate.optBoolean("offline")&&candidate.optLong("downloadBytes")>Math.max(8L*1024*1024,Runtime.getRuntime().maxMemory()/8))return;
        preloadTried = true;
        preload(candidate);
    }
    private void maybeStartCrossfade() {
        if("one".equals(repeat))return;

        if (!preloadReady || preloadPlayer == null || preloadTrack == null) return;
        float seconds=transitionSeconds(track,preloadTrack);
        if(seconds<=0)return;
        if (!prepared || player == null || !isPlaying()) return;
        try {
            long duration = audibleEnd(track,player.getDuration());
            long position = player.getCurrentPosition();
            if (duration <= 0 || duration-position>seconds*1000L+1500) return;
            if(plannedMix!=null&&plannedMix.matched&&plannedHandover==null&&position<plannedMix.startMs){
                final int epoch=generation;final String nextId=preloadTrack.optString("id");
                plannedHandover=()->{plannedHandover=null;if(epoch==generation&&preloadReady&&preloadTrack!=null&&nextId.equals(preloadTrack.optString("id"))&&isPlaying())transitionToPreloaded(true);};
                handler.postDelayed(plannedHandover,Math.max(0,(long)((plannedMix.startMs-position)/player.tempo())));return;
            }
            if(plannedHandover!=null)return;
            if(duration-position>seconds*1000L)return;
            transitionToPreloaded(true);
        } catch (Exception ignored) {}
    }
    private void preload(JSONObject next) {
        final int epoch = ++preloadEpoch;
        preloadStartedAt = SystemClock.elapsedRealtime();
        preloadSourceResolvedMs = 0; preloadPreparedMs = 0; preloadReady = false;
        CinePlayer media = new CinePlayer();
        preloadPlayer = media; preloadTrack = next;
        media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        media.setVolume(0, 0);
        media.setPlayWhenReady(false);
        DjSpeech.get(this).prepare(next);media.djProcessing(!next.optString("djSession").isEmpty()||!next.optString("mixSession").isEmpty());
        media.setOnPreparedListener(value -> {
            if (epoch != preloadEpoch || preloadPlayer != media) return;
            preloadPreparedMs = SystemClock.elapsedRealtime() - preloadStartedAt;
            preloadReady = true;
            if(waitingForPreload){waitingForPreload=false;transitionToPreloaded(false);return;}
            warmFollowing(next);handler.postDelayed(this::analyseDecks,500);
            publish();
        });
        media.setOnErrorListener((value, what, extra) -> { if (epoch == preloadEpoch && preloadPlayer == media) dropPreload(media,new IOException(media.failureDetail())); return true; });
        attachPreloadSource(media, next, epoch);
    }
    private void attachPreloadSource(CinePlayer media, JSONObject next, int epoch) {
        try {
            if (new OfflineVault(this).contains(next.getString("id"))) {
                next.put("offline", true);
                String id = next.getString("id");
                preloadTask = loader.submit(() -> {
                    try {
                        byte[] bytes = new OfflineVault(this).open(id);
                        handler.post(() -> {
                            if (epoch != preloadEpoch || preloadPlayer != media) { Arrays.fill(bytes, (byte)0); return; }
                            try {
                                MemoryAudio source = new MemoryAudio(bytes);
                                preloadMemory = source;
                                media.setDataSource(this, source); media.prepareAsync();
                            } catch (Exception error) { Arrays.fill(bytes, (byte)0); dropPreload(media,error); }
                        });
                    } catch (Exception error) { handler.post(() -> { if (epoch == preloadEpoch && preloadPlayer == media) dropPreload(media,error); }); }
                });
            } else {
                if (new OfflineVault(this).hasEntry(next.optString("id")) || next.optBoolean("offline") || next.optLong("downloadBytes") > 0) {
                    dropPreload(media, new IOException("Saved audio is unavailable locally")); return;
                }
                next.put("offline", false);
                preloadTask = loader.submit(() -> {
                    try {
                        String url = next.optString("url");
                        if (url.isEmpty()) url = StreamResolver.resolveTrack(next, preloadFailures>0?"low":audioQuality, () -> epoch != preloadEpoch || Thread.currentThread().isInterrupted(), connection -> {
                            preloadResolvingConnection.set(connection);
                            if (epoch != preloadEpoch || Thread.currentThread().isInterrupted()) {
                                if (preloadResolvingConnection.compareAndSet(connection, null)) connection.disconnect();
                            }
                        });
                        if (!MainActivity.allowedNetworkUrl(url) || !new java.net.URL(url).getHost().endsWith(".googlevideo.com")) throw new IOException("Unsupported audio address");
                        final String resolved = url;final String sourceId=StreamResolver.resolvedId(next.optString("id"),preloadFailures>0?"low":audioQuality);
                        handler.post(() -> {
                            if (epoch != preloadEpoch || preloadPlayer != media) return;
                            preloadSourceResolvedMs = SystemClock.elapsedRealtime() - preloadStartedAt;
                            try {
                                Map<String, String> headers = new HashMap<>(); headers.put("User-Agent", "Mozilla/5.0"); headers.put("Referer", "https://music.youtube.com/");
                                next.put("playbackSourceId",sourceId);media.setDataSource(this, android.net.Uri.parse(resolved), headers); media.prepareAsync();
                            } catch (Exception error) { dropPreload(media,error); }
                        });
                    } catch (Exception error) { handler.post(() -> { if (epoch == preloadEpoch && preloadPlayer == media) dropPreload(media,error); }); }
                    finally { HttpURLConnection connection = preloadResolvingConnection.getAndSet(null); if (connection != null) connection.disconnect(); }
                });
            }
        } catch (Exception error) { dropPreload(media,error); }
    }
    private void transitionToPreloaded(boolean allowCrossfade) {
        cancelSleepFade();
        CinePlayer incoming = preloadPlayer;
        JSONObject incomingTrack = preloadTrack;
        long sourceResolved = preloadSourceResolvedMs, preparedTime = preloadPreparedMs;
        if (incoming == null || incomingTrack == null) { status = "ended"; playWhenReady = false; publish(); advance(1, true); return; }
        DjSpeech.stopIfActive();djVoiceAudible=false;djIntroPending=false;speechDuckGain=1;
        if(voiceEnvelope!=null){handler.removeCallbacks(voiceEnvelope);voiceEnvelope=null;}
        incoming.setDucking(1);if(player!=null)player.setDucking(1);
        CinePlayer outgoing = player;
        boolean shouldPlay = playWhenReady;
        float fadeSeconds = transitionSeconds(track,incomingTrack);
        if(manualMixStart&&fadeSeconds<.25f)fadeSeconds=4;
        String fadeStyle=transitionStyle(track,incomingTrack);
        JSONObject outgoingTrack=track;
        if (outgoing != null) {
            try {
                long remaining = audibleEnd(track,outgoing.getDuration()) - outgoing.getCurrentPosition();
                if (remaining >= 0) fadeSeconds = Math.min(fadeSeconds, remaining / 1000f);
            } catch (Exception ignored) {}
        }
        boolean narrating=shouldPlay&&needsDjIntro(incomingTrack);
        boolean crossfade = allowCrossfade && fadeSeconds >= 0.25f && shouldPlay && outgoing != null;
        preloadEpoch++;
        preloadPlayer = null; preloadTrack = null; preloadReady = false; preloadTask = null; preloadMemory = null;
        preloadTried = false;
        preloadFailures = 0; preloadRetryAt = 0;
        generation++;
        int epoch = generation;
        assignDeck(incomingTrack);
        player = incoming; track = incomingTrack; prepared = true; playWhenReady = shouldPlay;djIntroPending=narrating;
        configureTrackMix(incomingTrack);
        DjMixPlan plan=plannedMix;plannedMix=null;
        if(plan!=null&&plan.matched&&allowCrossfade){incoming.setTempo(plan.rate);mixSync=plan.barAligned?"bar aligned":"beat aligned";}else{incoming.setTempo(1);mixSync="crossfade";}
        DjAnalysis.Recording measured=djAnalysis==null?null:djAnalysis.get(analysisKey(incomingTrack));
        incoming.setAnalysisGain(djOption("djLevel")&&measured!=null?DjSignal.gain(measured.head):1);
        recoveryAttempts = 0; loadArtwork(track);
        sourceResolvedMs = sourceResolved; preparedMs = preparedTime;
        loadStartedAt = SystemClock.elapsedRealtime() - Math.max(0, preparedTime);
        bindActiveCallbacks(incoming, epoch);
        releaseEqualizer();
        if (crossfade) {
            incoming.setVolume(0, 0);
            incoming.start();
            applyEqualizer();
            fadingOut = outgoing;
            mixingFrom=outgoingTrack;
            startCrossfade(epoch, fadeSeconds,fadeStyle);
        } else {
            incoming.setVolume(1, 1);
            if (shouldPlay) incoming.start();
            applyEqualizer();
            if (outgoing != null) outgoing.release();
        }
        status = shouldPlay ? "playing" : "paused";
        publish(); updateNotification(); startForeground(1, notification());
        djIntroPending=false;if(narrating)handler.postDelayed(()->{if(epoch==generation)beginDjIntro(epoch);},crossfade?(long)(fadeSeconds*1000)+100:0);
        else if(!crossfade)restoreNaturalTempo();
    }
    private void startCrossfade(int epoch, float seconds,String style) {
        final CinePlayer incoming = player;
        final CinePlayer outgoing = fadingOut;
        final long duration = Math.max(250, (long)(seconds * 1000));
        final MixTimeline timeline=new MixTimeline(SystemClock.elapsedRealtime(),duration);
        mixTimeline=timeline;
        crossfadeRunnable = new Runnable() {
            boolean audioStarted;long lastTick=SystemClock.elapsedRealtime();
            @Override public void run() {
                if (epoch != generation || player != incoming || fadingOut != outgoing) return;
                long now=SystemClock.elapsedRealtime(),delta=now-lastTick;lastTick=now;if(!playWhenReady){timeline.delay(delta);handler.postDelayed(this,50);return;}
                if(audioStarted&&!incoming.isPlaying()){timeline.delay(delta);handler.postDelayed(this,25);return;}
                if(!audioStarted){if(!incoming.isPlaying()){outgoing.setVolume(1,1);incoming.setVolume(0,0);handler.postDelayed(this,25);return;}audioStarted=true;if(!timeline.manual()){timeline.hold(0);timeline.resume(SystemClock.elapsedRealtime());}}
                float progress = timeline.position(SystemClock.elapsedRealtime());
                try{if(!outgoing.isPlaying())progress=1;}catch(Exception ignored){progress=1;}
                mixProgress=progress;
                float shaped=progress;if(djOption("djVocalSafe")&&vocalAt(track,incoming.getCurrentPosition(),incoming.getCurrentPosition()+1500)&&vocalAt(mixingFrom,outgoing.getCurrentPosition(),outgoing.getCurrentPosition()+1500))shaped=progress*progress*(3-2*progress);
                float[] gains=MixEnvelope.gains(style,shaped);
                float ceiling=djOption("djLevel")?1f/Math.max(1,gains[0]+gains[1]):1;
                float outGain=gains[0]*ceiling,inGain=gains[1]*ceiling;
                if(djOption("djBass")){incoming.setBass(.2f+.8f*progress);outgoing.setBass(1-.8f*progress);}
                incoming.setVolume(inGain, inGain);
                try { outgoing.setVolume(outGain, outGain); } catch (Exception ignored) {}
                if (progress >= 1f) {
                    crossfadeRunnable = null; fadingOut = null;mixingFrom=null;mixProgress=0;mixTimeline=null;
                    incoming.setVolume(1, 1);incoming.setBass(1);restoreNaturalTempo();
                    if (outgoing != null) outgoing.release();
                    publish();
                    return;
                }
                handler.postDelayed(this, 50);
            }
        };
        handler.post(crossfadeRunnable);
    }
    private void cancelCrossfade() {
        mixingFrom=null;mixProgress=0;mixTimeline=null;plannedMix=null;
        if(plannedHandover!=null){handler.removeCallbacks(plannedHandover);plannedHandover=null;}
        if(tempoRestore!=null){handler.removeCallbacks(tempoRestore);tempoRestore=null;}
        if(player!=null){player.setTempo(1);player.setBass(1);}mixSync="crossfade";
        if (crossfadeRunnable != null) { handler.removeCallbacks(crossfadeRunnable); crossfadeRunnable = null; }
        if (fadingOut != null) { try { fadingOut.release(); } catch (Exception ignored) {} fadingOut = null; }
        if (prepared && player != null) player.setVolume(1, 1);
    }
    private void returnToOutgoingDeck() {
        if(fadingOut==null||mixingFrom==null)return;
        CinePlayer incoming=player,previous=fadingOut;JSONObject previousTrack=mixingFrom;
        if(crossfadeRunnable!=null)handler.removeCallbacks(crossfadeRunnable);
        crossfadeRunnable=null;fadingOut=null;mixingFrom=null;mixTimeline=null;mixProgress=0;
        generation++;player=previous;track=previousTrack;prepared=true;mixDeck=1-mixDeck;
        player.setVolume(1,1);if(incoming!=null)incoming.release();
        configureTrackMix(track);bindActiveCallbacks(player,generation);loadArtwork(track);
        releaseEqualizer();applyEqualizer();
        cancelPreload();preloadTried=false;preloadFailures=0;preloadRetryAt=0;
        try{lastTvPosition=player.getCurrentPosition();}catch(Exception ignored){}
        status=playWhenReady?"playing":"paused";publish();updateNotification();
    }
    private void cancelPreload() {
        if(plannedHandover!=null){handler.removeCallbacks(plannedHandover);plannedHandover=null;}plannedMix=null;
        cancelLookahead();
        preloadEpoch++;
        if (preloadTask != null) { preloadTask.cancel(true); preloadTask = null; }
        HttpURLConnection connection = preloadResolvingConnection.getAndSet(null);
        if (connection != null) connection.disconnect();
        if (preloadPlayer != null) { try { preloadPlayer.release(); } catch (Exception ignored) {} preloadPlayer = null; }
        if (preloadMemory != null) { try { preloadMemory.close(); } catch (Exception ignored) {} preloadMemory = null; }
        preloadTrack = null; preloadReady = false;waitingForPreload=false;
    }
    private void cancelLookahead() {
        lookaheadEpoch++;
        if (lookaheadTask != null) { lookaheadTask.cancel(true); lookaheadTask = null; }
        HttpURLConnection connection = lookaheadConnection.getAndSet(null);
        if (connection != null) connection.disconnect();
    }
    private void warmFollowing(JSONObject reserved) {
        cancelLookahead();
        if (track != null && track.optBoolean("offline")) return;
        if ("one".equals(repeat)) return;
        final int epoch = lookaheadEpoch;
        final String quality = audioQuality;
        final ArrayList<String> ids = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject item = queue.optJSONObject(i);
            if (item != null && reserved.optString("id").equals(item.optString("id"))) { at = i; break; }
        }
        if (at < 0) return;
        for (int step = 1; step < queue.length() && ids.size() < 2; step++) {
            int index = at + step;
            if (index >= queue.length()) { if (!"all".equals(repeat) && !shuffle) break; index %= queue.length(); }
            JSONObject item = queue.optJSONObject(index); if (item == null) continue;
            String id = item.optString("id");
            if (id.isEmpty() || id.equals(reserved.optString("id")) || (track != null && id.equals(track.optString("id"))) || (shuffle && shufflePlayed.contains(id))) continue;
            ids.add(id);
        }
        if (ids.isEmpty()) return;
        lookaheadTask = lookaheadLoader.submit(() -> {
            try {
                for (String id : ids) {
                    if (epoch != lookaheadEpoch || Thread.currentThread().isInterrupted()) return;
                    if (new OfflineVault(this).contains(id)) continue;
                    // Resolve/probe only; audio buffering is limited to the reserved next player.
                    try { StreamResolver.resolve(id, quality, () -> epoch != lookaheadEpoch || Thread.currentThread().isInterrupted(), connection -> {
                        lookaheadConnection.set(connection);
                        if (epoch != lookaheadEpoch || Thread.currentThread().isInterrupted()) {
                            if (lookaheadConnection.compareAndSet(connection,null)) connection.disconnect();
                        }
                    }); } catch (Exception ignored) { /* Actual playback retains its normal recovery path. */ }
                    finally { HttpURLConnection connection = lookaheadConnection.getAndSet(null); if (connection != null) connection.disconnect(); }
                }
            } finally { /* Cancellation is generation-fenced and never changes current playback. */ }
        });
    }
    private void dropPreload(CinePlayer expected){dropPreload(expected,null);}
    private void dropPreload(CinePlayer expected,Throwable cause) {
        if (expected != null && preloadPlayer != expected) return;
        JSONObject failed=preloadTrack;boolean wasWaiting=waitingForPreload,resume=playWhenReady;
        if(failed!=null)StreamResolver.invalidate(failed.optString("id"));
        PlaybackFailure reason=cause==null?null:PlaybackFailure.from(cause);
        cancelPreload();preloadFailures++;preloadTried=false;
        preloadRetryAt=SystemClock.elapsedRealtime()+1000;
        if(reason!=null&&"unavailable".equals(reason.category)&&failed!=null&&track!=null&&!track.optString("djSession").isEmpty()&&track.optString("djSession").equals(failed.optString("djSession"))){
            JSONArray remaining=new JSONArray();for(int i=0;i<queue.length();i++){JSONObject song=queue.optJSONObject(i);if(song!=null&&!failed.optString("id").equals(song.optString("id")))remaining.put(song);}queue=remaining;preloadFailures=0;
            Events.send(this,"djUnavailable",Events.json("id",failed.optString("id"),"notify",false));publish();
        }
        if(wasWaiting){advance(1,true);playWhenReady=resume;}
    }
    private void cancelLoad() {
        if (loadTask != null) { loadTask.cancel(true); loadTask = null; }
        HttpURLConnection connection = resolvingConnection.getAndSet(null);
        if (connection != null) connection.disconnect();
    }
    void setQueue(JSONArray songs, boolean shuffle, String repeat) {
        if (track == null || songs == null || !songs.toString().contains(track.optString("id"))) shufflePlayed.clear();
        String nextRepeat = Arrays.asList("off", "all", "one").contains(repeat) ? repeat : "off";
        boolean keepWarm = validWarmQueue(songs, shuffle, nextRepeat);
        this.queue = songs == null ? new JSONArray() : songs;
        if(track!=null){for(int i=0;i<this.queue.length();i++){JSONObject item=this.queue.optJSONObject(i);if(item!=null&&track.optString("id").equals(item.optString("id"))){Iterator<String> keys=item.keys();while(keys.hasNext()){String key=keys.next();if(key.startsWith("dj")&&!key.equals("djDeck"))try{track.put(key,item.opt(key));}catch(Exception ignored){}}if(!item.has("djIntro"))track.remove("djIntro");DjSpeech.get(this).prepare(track);break;}}
            configureTrackMix(track);applyMeasuredLevel();}
        if(preloadTrack!=null){for(int i=0;i<this.queue.length();i++){JSONObject item=this.queue.optJSONObject(i);if(item!=null&&preloadTrack.optString("id").equals(item.optString("id"))){Iterator<String> keys=item.keys();while(keys.hasNext()){String key=keys.next();if(key.startsWith("dj")&&!key.equals("djDeck"))try{preloadTrack.put(key,item.opt(key));}catch(Exception ignored){}}if(!item.has("djIntro"))preloadTrack.remove("djIntro");DjSpeech.get(this).prepare(preloadTrack);break;}}}

        if (!keepWarm) { cancelPreload(); preloadTried = false; preloadFailures = 0; preloadRetryAt = 0; }
        this.shuffle = shuffle;
        this.repeat = nextRepeat;
        prepareMixPlan();publish();
    }
    private boolean validWarmQueue(JSONArray songs, boolean nextShuffle, String nextRepeat) {
        if (preloadTrack == null || track == null || songs == null || shuffle != nextShuffle || !repeat.equals(nextRepeat)) return false;
        String current = track.optString("id"), warm = preloadTrack.optString("id");
        if ("one".equals(nextRepeat)) return warm.equals(current);
        int at = -1, warmAt = -1;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject item = songs.optJSONObject(i); if (item == null) continue;
            if (current.equals(item.optString("id"))) at = i;
            if (warm.equals(item.optString("id"))) warmAt = i;
        }
        if (warmAt < 0) return false;
        if (nextShuffle) return !warm.equals(current) || songs.length() == 1;
        int expected = at + 1;
        if (expected >= songs.length() && "all".equals(nextRepeat)) expected = 0;
        return warmAt == expected;
    }
    static JSONObject idleSnapshot() {
        return Events.json("track", JSONObject.NULL, "status", "idle", "positionMs", 0, "durationMs", 0,
            "queue", new JSONArray(), "shuffle", false, "repeat", "off", "output", "System default", "sleepDeadline", 0, "sleepEndOfSong", false);
    }
    String snapshot() { return snapshotJson; }
    void sleepTimer(double minutes, boolean endOfSong) {
        cancelSleepFade();
        clearSleepTimer();
        if (Double.isFinite(minutes) && minutes > 0 && track != null) {
            if (endOfSong) {
                sleepTrackId = track.optString("id");
                sleepDeadline = Long.MAX_VALUE; // Special value: sleep at end of song
            } else {
                long delay = (long)(Math.min(minutes, 24 * 60) * 60_000);
                sleepDeadline = System.currentTimeMillis() + delay;
                sleepAtElapsed = SystemClock.elapsedRealtime() + delay;
                handler.postDelayed(sleep, delay);
            }
        }
        publish();
    }
    
    private void checkSleepTimer() {
        // Check if we should sleep at end of song
        if (sleepTrackId != null && track != null && !sleepTrackId.equals(track.optString("id"))) {
            // Track changed, clear the end-of-song timer
            sleepTrackId = null;
        }
        // Check time-based sleep timer
        if (sleepDeadline > 0 && sleepDeadline != Long.MAX_VALUE && SystemClock.elapsedRealtime() >= sleepAtElapsed) {
            clearSleepTimer();
            commandLocal("pause", 0);
        }
    }
    
    private void clearSleepTimer() {
        handler.removeCallbacks(sleep); sleepDeadline = 0; sleepAtElapsed = 0; sleepTrackId = null;
    }
    private void beginSleepFade() {
        cancelCrossfade();
        publish();
        if (!prepared || player == null) { commandLocal("pause", 0); return; }
        cancelSleepFade();
        final int epoch = generation;
        final long started = SystemClock.elapsedRealtime();
        sleepFade = new Runnable() {
            @Override public void run() {
                if (epoch != generation || !prepared || player == null) { sleepFade = null; return; }
                float progress = Math.min(1f, (SystemClock.elapsedRealtime() - started) / (float)SLEEP_FADE_MS);
                float volume = Math.max(0f, 1f - progress);
                player.setVolume(volume, volume);
                if (progress >= 1f) {
                    sleepFade = null;
                    commandLocal("pause", 0);
                    if (prepared && player != null) player.setVolume(1, 1);
                } else handler.postDelayed(this, 100);
            }
        };
        handler.post(sleepFade);
    }
    private void cancelSleepFade() {
        if (sleepFade != null) { handler.removeCallbacks(sleepFade); sleepFade = null; }
        if (prepared && player != null) player.setVolume(1, 1);
    }
    boolean configureEqualizer(boolean enabled, int[] bands) {
        equalizerEnabled = enabled;
        if (bands != null && bands.length == 5) equalizerBands = bands.clone();
        boolean applied = !prepared || applyEqualizer();
        publish();
        return applied;
    }
    private void releaseEqualizer() {
        if (equalizer != null) { try { equalizer.release(); } catch (Exception ignored) {} equalizer = null; }
    }
    private boolean applyEqualizer() {
        try {
            releaseEqualizer();
            if (!prepared || player == null) return true;
            equalizer = new Equalizer(0, player.getAudioSessionId());
            short[] range = equalizer.getBandLevelRange();
            short count = equalizer.getNumberOfBands();
            JSONArray frequencies = new JSONArray();
            for (short band = 0; band < Math.min(count, 5); band++) {
                frequencies.put(equalizer.getCenterFreq(band) / 1000);
                int millibels = Math.max(-12, Math.min(12, equalizerBands[band])) * 100;
                short level = (short)Math.max(range[0], Math.min(range[1], millibels));
                equalizer.setBandLevel(band, level);
            }
            equalizer.setEnabled(equalizerEnabled);
            equalizerInfo = Events.json("ready", true, "available", count > 0, "bandCount", count, "frequencies", frequencies,
                "minDb", Math.max(-12, range[0] / 100), "maxDb", Math.min(12, range[1] / 100));
            return true;
        } catch (Exception error) {
            if (equalizer != null) { try { equalizer.release(); } catch (Exception ignored) {} equalizer = null; }
            equalizerInfo = Events.json("ready", true, "available", false);
            return !equalizerEnabled;
        }
    }
    private JSONObject nextTrack(int direction, boolean ended) throws Exception {
        if (track == null) return null;
        if (ended && "one".equals(repeat)) return new JSONObject(track.toString());
        if (queue.length() == 0) return null;
        int current = -1; for (int i = 0; i < queue.length(); i++) if (queue.getJSONObject(i).optString("id").equals(track.optString("id"))) { current = i; break; }
        int next = current + direction;
        if (shuffle && direction > 0 && queue.length() > 1) {
            shufflePlayed.add(track.optString("id"));
            java.util.List<Integer> choices = new java.util.ArrayList<>();
            for (int i=0;i<queue.length();i++) if (!shufflePlayed.contains(queue.getJSONObject(i).optString("id"))) choices.add(i);
            next = choices.isEmpty() ? queue.length() : choices.get(new Random().nextInt(choices.size()));
            if (choices.isEmpty() && "all".equals(repeat)) shufflePlayed.clear();
        }
        if (next < 0 || next >= queue.length()) {
            if ("all".equals(repeat)) next = direction > 0 ? 0 : queue.length() - 1;
            else return null;
        }
        return new JSONObject(queue.getJSONObject(next).toString());
    }
    private void advance(int direction, boolean ended) {
        if (track == null) return;
        try {
            if (direction < 0 && prepared && player.getCurrentPosition() > PREVIOUS_RESTART_MS) { commandLocal("seek", 0); return; }
            if (direction > 0 && preloadReady && preloadPlayer != null && preloadTrack != null && (ended || !"one".equals(repeat))) {
                if (!ended) playWhenReady = true;
                transitionToPreloaded(!ended&&track!=null&&(!track.optString("djSession").isEmpty()||!track.optString("mixSession").isEmpty())); return;
            }
            JSONObject next = nextTrack(direction, ended);
            if (next == null) { if (direction < 0 && prepared) commandLocal("seek", 0); else publish(); return; }
            load(next);
        } catch (Exception error) { fail("The next song could not be played."); }
    }
    private boolean isPlaying() { try { return prepared && player != null && player.isPlaying(); } catch (Exception ignored) { return false; } }
    private boolean isAudible() { return isPlaying() || playWhenReady || "playing".equals(status) || "loading".equals(status); }
    private boolean isBluetoothOutput() {
        try { AudioDeviceInfo route = player == null ? null : player.getRoutedDevice(); return route != null && isBluetoothDevice(route.getType()); }
        catch (Exception ignored) { return false; }
    }
    private static boolean containsBluetoothOutput(AudioDeviceInfo[] devices) {
        if (devices == null) return false;
        for (AudioDeviceInfo device : devices) if (device != null && isBluetoothDevice(device.getType())) return true;
        return false;
    }
    private static boolean isBluetoothDevice(int type) {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            || (Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER));
    }
    void command(String action, double value) {
        if (!CineConnect.get(this).route(action, value)) commandLocal(action, value);
    }

    void commandLocal(String action, double value) {
        if (action == null) return;
        try {
            switch (action) {
                case "mixposition":
                    if(!Double.isFinite(value)||!isPlaying()||djIntroPending)return;
                    if(fadingOut==null){
                        if(value<=.001||"one".equals(repeat)||!preloadReady||preloadPlayer==null||needsDjIntro(preloadTrack))return;
                        manualMixStart=true;
                        try{transitionToPreloaded(true);}finally{manualMixStart=false;}
                    }
                    if(mixTimeline!=null){mixTimeline.hold((float)value);mixProgress=mixTimeline.position(SystemClock.elapsedRealtime());publish();}
                    return;
                case "mixresume":
                    if(mixTimeline!=null&&mixTimeline.manual()){
                        if(mixTimeline.position(SystemClock.elapsedRealtime())<=.001f)returnToOutgoingDeck();
                        else{mixTimeline.resume(SystemClock.elapsedRealtime());publish();}
                    }
                    return;
                case "cue":
                    commandLocal("pause",0);
                    if(prepared&&player!=null)player.seekTo(0,MediaPlayer.SEEK_CLOSEST);
                    publish();return;
                case "cuenext":
                    if(!preloadReady||preloadPlayer==null)return;
                    transitionToPreloaded(false);
                    commandLocal("cue",0);return;
                case "pause":
                    cancelSleepFade(); cancelCrossfade(); resumeOnFocus = false; resumeAfterBluetoothDisconnect = false; lastRoutePauseAt = 0; playWhenReady = false;
                    if(djIntroPending){djIntroPending=false;DjSpeech.stopIfActive();}
                    if (prepared && player != null) player.pause();
                    status = "paused"; publish(); updateNotification(); audio.abandonAudioFocusRequest(focus); break;
                case "resume":
                    cancelSleepFade(); playWhenReady = true;
                    if(djIntroPending){publish();return;}
                    if(needsDjIntro(track)&&prepared&&!djIntroPending)handler.post(()->beginDjIntro(generation));
                    if (track != null && ("error".equals(status) || "ended".equals(status) || (!prepared && player == null))) { recoveryAttempts = 0; load(new JSONObject(track.toString())); return; }
                    if (prepared && player != null) {
                        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { status = "paused"; break; }
                        player.start(); status = "playing"; publish(); startForeground(1, notification());
                    } else if (player != null) status = "loading";
                    break;
                case "seek":
                    if (prepared && player != null && Double.isFinite(value)) {
                        player.seekTo(Math.max(0, Math.min(player.getDuration(), (long)value)), MediaPlayer.SEEK_CLOSEST);
                        return;
                    }
                    break;
                case "setcrossfade":
                    defaultCrossfadeDuration=(float)Math.max(0,Math.min(20,value));
                    if(track!=null)configureTrackMix(track);else setCrossfade(value>0,(float)value);
                    break;
                case "mixstyle":
                    if(track!=null&&!track.optString("djSession").isEmpty())track.put("djMixStyle",new String[]{"smooth","linear","rise","dip"}[Math.max(0,Math.min(3,(int)value))]);
                    break;
                case "djvolume":
                    if(track!=null&&Double.isFinite(value))track.put("djVoiceVolume",Math.max(.1,Math.min(1,value)));
                    break;
                case "djvoice":
                    if(track!=null&&!track.optString("djSession").isEmpty()){
                        track.put("djVoice",value>0);
                        if(value<=0){track.remove("djIntro");if(djIntroPending){djIntroPending=false;DjSpeech.stopIfActive();if(playWhenReady&&prepared)commandLocal("resume",0);}}
                    }
                    break;
                case "setgapless":
                    setGapless(value > 0);
                    break;
                case "setquality":
                    setAudioQuality(value >= 3 ? "high" : value >= 2 ? "normal" : value >= 1 ? "low" : "auto");
                    break;
                case "next": case "previous":
                    advance(action.equals("previous") ? -1 : 1, false); return;
                case "stop":
                    cancelSleepFade(); cancelCrossfade(); cancelPreload();
                    clearSleepTimer();
                    resumeAfterBluetoothDisconnect = false; lastRoutePauseAt = 0;
                    generation++; prepared = false; playWhenReady = false; status = "idle";djIntroPending=false;DjSpeech.stopIfActive();
                    cancelLoad();
                    if (player != null) { player.release(); player = null; }
                    audio.abandonAudioFocusRequest(focus); publish();
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
                    return;
            }
        } catch (Exception error) { fail("Playback could not continue. Try playing the track again."); }
    }
    void publish() {
        long position = tv ? lastTvPosition : 0, duration = track == null ? 0 : track.optLong("durationMs");
        try {
            if (prepared && player != null) {
                position = player.getCurrentPosition(); duration = player.getDuration();
                if (position > 0) lastTvPosition = position;
            }
        } catch (Exception ignored) {}
        String output = "System default";
        try { AudioDeviceInfo route = player == null ? null : player.getRoutedDevice(); if (route != null) output = route.getProductName().toString(); } catch (Exception ignored) {}
        JSONObject state = Events.json("track", track == null ? JSONObject.NULL : track, "status", status, "positionMs", position, "durationMs", duration, "error", error,"djSpeaking",djVoiceAudible,"djMixing",fadingOut!=null&&track!=null&&!track.optString("djSession").isEmpty(),
            "playbackRate",player==null?1:player.tempo(),"djAnalysis",analysisFeedback(),"mixing",fadingOut!=null,"mixDeck",mixDeck,"mixingFrom",mixingFrom==null?JSONObject.NULL:mixingFrom,"mixProgress",mixTimeline==null?mixProgress:mixTimeline.position(SystemClock.elapsedRealtime()),"mixManual",mixTimeline!=null&&mixTimeline.manual(),"mixRemainingMs",mixTimeline==null?0:mixTimeline.remaining(SystemClock.elapsedRealtime()),"preparedNext",preloadTrack==null?JSONObject.NULL:preloadTrack,"nextReady",preloadReady,
            "queue", queue, "shuffle", shuffle, "repeat", repeat, "output", output, "sleepDeadline", sleepDeadline, "sleepEndOfSong", sleepTrackId != null, "equalizer", equalizerInfo,
            "sourceResolvedMs", sourceResolvedMs, "preparedMs", preparedMs);
        snapshotJson = state.toString();
        CineConnect.get(this).localState(state);

    }
    private JSONObject surfaceState;
    private android.graphics.Bitmap surfaceArtwork;
    private String surfaceCover = "";
    private String surfaceNoticeKey = "";
    void present(JSONObject state) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { handler.post(() -> present(state)); return; }
        if (instance != this) return;
        surfaceState = state;
        JSONObject track = state.optJSONObject("track");
        String status = state.optString("status", "paused");
        long position = state.optLong("positionMs"), duration = state.optLong("durationMs");
        String cover = track == null ? "" : track.optString("cover");
        if (!cover.equals(surfaceCover)) {
            surfaceCover = cover;
            surfaceArtwork = MediaArtwork.cached(cover);
            if (!cover.isEmpty()) MediaArtwork.load(this, cover, image -> {
                if (instance == this && cover.equals(surfaceCover)) { surfaceArtwork = image; present(surfaceState); }
            });
        }
        android.graphics.Bitmap artwork = surfaceArtwork;
        session.setActive(track != null && !status.equals("idle"));
        int playbackState = status.equals("playing") ? PlaybackState.STATE_PLAYING : status.equals("loading") ? PlaybackState.STATE_BUFFERING : status.equals("error") ? PlaybackState.STATE_ERROR : PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)
            .setState(playbackState, position, status.equals("playing") ? (float)state.optDouble("playbackRate",1) : 0).build());
        String nextMetadataKey = track == null ? "" : track.toString() + ":" + duration + ":" + (artwork == null ? 0 : artwork.hashCode());
        if (track != null && !nextMetadataKey.equals(metadataKey)) {
            metadataKey = nextMetadataKey;
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.optString("id"))
            .putString(MediaMetadata.METADATA_KEY_TITLE, MediaTitles.song(track))
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.optString("artist"))
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.optString("djSession").isEmpty() ? "Cine music" : "Dj Cine")
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaTitles.song(track))
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, track.optString("artist"))
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, track.optString("djSession").isEmpty() ? "Cine music" : "Dj Cine session")
            .putString(MediaMetadata.METADATA_KEY_ART_URI, cover)
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, cover)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, cover)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, duration);
            if (artwork != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork).putBitmap(MediaMetadata.METADATA_KEY_ART, artwork).putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork);
            session.setMetadata(metadata.build());
        }
        String noticeKey = nextMetadataKey + ":" + status + ":" + state.optString("remoteDeviceName");
        if(track==null){session.setMetadata(null);metadataKey="";}
        JSONArray items=track==null?null:state.optJSONArray("queue");
        if(items!=systemQueue){
            systemQueue=items;
            java.util.List<MediaSession.QueueItem> rows=new java.util.ArrayList<>();
            if(items!=null)for(int index=0;index<Math.min(200,items.length());index++){
                JSONObject song=items.optJSONObject(index);if(song!=null)rows.add(new MediaSession.QueueItem(description(song),index));
            }
            session.setQueue(rows);session.setQueueTitle(track == null || track.optString("djSession").isEmpty() ? "Cine music queue" : "Dj Cine queue");notifyChildrenChanged("current");
        }
        if (!noticeKey.equals(surfaceNoticeKey)) { surfaceNoticeKey = noticeKey;if(track==null)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(1);else updateNotification(); }
        String widgetState = (track == null ? "" : track.optString("id")) + status;
        if (!widgetState.equals(lastWidgetState) || SystemClock.elapsedRealtime() - lastWidgetUpdate >= (tv ? 4000 : 1000)) {
            lastWidgetState = widgetState; lastWidgetUpdate = SystemClock.elapsedRealtime(); MusicWidgetProvider.updateAll(this);
        }
    }
    private void loadArtwork(JSONObject next) {
        String address = next.optString("cover");
        if (address.equals(artworkAddress)) return;
        artworkAddress = address; artwork = MediaArtwork.cached(address); metadataKey = "";
        if (next.optBoolean("offline")) return;
        MediaArtwork.load(this, address, image -> {
            if (instance != this || !address.equals(artworkAddress)) return;
            artwork = image; metadataKey = ""; lastWidgetUpdate = 0; publish(); updateNotification();
        });
    }
    void artistArtwork(String id,String url){
        if(tv||track==null||!track.optString("id").equals(id)||!track.optBoolean("videoSource")||url.equals(track.optString("cover")))return;
        try{track.put("cover",url);loadArtwork(track);publish();updateNotification();}catch(Exception ignored){}
    }
    private void watchTvBuffer(int epoch, long timeout) {
        if (tvStall != null) handler.removeCallbacks(tvStall);
        tvStall = () -> { if (epoch == generation && "loading".equals(status) && playWhenReady) recoverStream(new java.net.SocketTimeoutException("Audio startup or buffering timed out")); };
        handler.postDelayed(tvStall, timeout);
    }
    private void cancelTvRecovery() {
        if (tvRetry != null) handler.removeCallbacks(tvRetry);
        if (tvStall != null) handler.removeCallbacks(tvStall);
        tvRetry = null; tvStall = null;
    }
    private void recoverStream(Throwable cause) {
        recoveryFailure=PlaybackFailure.from(cause);
        recordFailure(recoveryFailure.getMessage());
        if(!recoveryFailure.retryable){fail(recoveryFailure.userMessage);return;}
        recoverStream();
    }
    private void recoverStream() {
        if (track != null && track.optBoolean("offline")) {
            fail("This saved song could not be played locally. The download has been kept; no stream was requested.");
            return;
        }
        if (tvRetry != null) return;
        if (track == null || recoveryAttempts >= 2) {
            fail(recoveryFailure==null?"Playback was interrupted. Tap Play to retry, or choose a completed download.":recoveryFailure.userMessage);
            return;
        }
        try {
            android.net.ConnectivityManager network=getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities active=network==null?null:network.getNetworkCapabilities(network.getActiveNetwork());
            if(active==null||!active.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)){
                fail("You are offline. Reconnect to play this song, or choose a completed download.");return;
            }
        } catch(Exception ignored) { /* A capability query must not block source recovery. */ }
        recoveryAttempts++;
        final JSONObject retry;
        try {
            if(prepared&&player!=null)lastTvPosition=Math.max(0,player.getCurrentPosition());
            retry=new JSONObject(track.toString());
            retry.remove("url");retry.put("startPositionMs",lastTvPosition);retry.put("playbackRetry",true);
        } catch(Exception badTrack){fail("This song could not be reopened.");return;}
        final int epoch=++generation;
        final boolean shouldPlay=playWhenReady;
        cancelTvRecovery();cancelLoad();cancelCrossfade();cancelPreload();releaseEqualizer();
        DjSpeech.stopIfActive();djIntroPending=false;djVoiceAudible=false;speechDuckGain=1;
        if(player!=null){player.release();player=null;}
        prepared=false;status=shouldPlay?"loading":"paused";publish();updateNotification();
        tvRetry=()->{
            tvRetry=null;
            if(epoch!=generation||track==null)return;
            StreamResolver.invalidate(retry.optString("id"));
            try{boolean resume=shouldPlay&&playWhenReady;load(retry);playWhenReady=resume;}
            catch(Exception failure){recoveryFailure=PlaybackFailure.from(failure);fail(recoveryFailure.userMessage);}
        };
        handler.postDelayed(tvRetry,recoveryAttempts==1?500:1500);
    }
    private void recordFailure(String detail) {
        String safe = detail == null ? "Unknown media failure" : detail.replaceAll("https?://\\S+", "[URL omitted]");
        getSharedPreferences("cine_playback_diagnostics", MODE_PRIVATE).edit().putString("last_failure",
            Events.json("at", System.currentTimeMillis(), "id", track == null ? "" : track.optString("id"),
                "platform", BuildConfig.CINE_PLATFORM, "category",recoveryFailure==null?"unknown":recoveryFailure.category,"attempt",recoveryAttempts,"error", safe.substring(0, Math.min(1000, safe.length()))).toString()).apply();
    }
    private boolean continueDjSet(){
        if(track==null||!playWhenReady||track.optString("djSession").isEmpty()||recoveryFailure==null||unavailableSkips>=3)return false;
        if(!"unavailable".equals(recoveryFailure.category)&&!"decoder".equals(recoveryFailure.category))return false;
        String failedId=track.optString("id"),sessionId=track.optString("djSession");
        skippedUnavailable.add(failedId);int current=-1;
        for(int i=0;i<queue.length();i++){JSONObject row=queue.optJSONObject(i);if(row!=null&&failedId.equals(row.optString("id"))){current=i;break;}}
        for(int i=current+1;i<queue.length();i++){
            JSONObject candidate=queue.optJSONObject(i);if(candidate==null||!sessionId.equals(candidate.optString("djSession"))||skippedUnavailable.contains(candidate.optString("id")))continue;
            try{JSONObject next=new JSONObject(candidate.toString());next.remove("url");next.put("startPositionMs",0);unavailableSkips++;
                Events.send(this,"djUnavailable",Events.json("id",failedId,"notify",unavailableSkips==1));
                load(next);return true;
            }catch(Exception ignored){return false;}
        }
        return false;
    }
    private void fail(String message) {
        recordFailure(recoveryFailure==null?message:recoveryFailure.getMessage());
        if(continueDjSet())return;
        cancelTvRecovery();
        if (track != null) StreamResolver.invalidate(track.optString("id"));
        cancelSleepFade(); cancelCrossfade(); cancelPreload();
        generation++;djIntroPending=false;DjSpeech.stopIfActive(); error = message; status = "error"; prepared = false; playWhenReady = false; resumeOnFocus = false; resumeAfterBluetoothDisconnect = false; lastRoutePauseAt = 0;
        cancelLoad();
        releaseEqualizer();
        if (player != null) { player.release(); player = null; }
        publish(); updateNotification(); audio.abandonAudioFocusRequest(focus); stopForeground(STOP_FOREGROUND_DETACH);
    }
    private PendingIntent action(String action) {
        return PendingIntent.getService(this, action.hashCode(), PlaybackService.intent(this).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification() {
        JSONObject track = surfaceState == null ? this.track : surfaceState.optJSONObject("track");
        android.graphics.Bitmap artwork = surfaceState == null ? this.artwork : surfaceArtwork;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("openPlayer", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String visibleStatus = surfaceState == null ? status : surfaceState.optString("status");
        boolean playing = visibleStatus.equals("playing") || visibleStatus.equals("loading");
        Notification.Builder builder = new Notification.Builder(this, "playback")
            .setSmallIcon(R.drawable.ic_cine_notification)
            .setContentTitle(track == null ? "Cine music" : "Cine music · " + MediaTitles.song(track))
            .setContentText(track == null ? "Ready to play" : track.optString("artist"))
            .setSubText(track != null && !track.optString("djSession").isEmpty() ? "Cine music · Dj Cine" : "Cine music")
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setShowWhen(false)
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "Previous", action("previous")).build())
            .addAction(new Notification.Action.Builder(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", action(playing ? "pause" : "resume")).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", action("next")).build());
        if(tv)builder.extend(new Notification.TvExtender().setChannelId("playback").setContentIntent(open));
        
        // Add large icon (album art) if available
        if (artwork != null) builder.setLargeIcon(artwork);
        
        // Add color styling based on album art (would extract dominant color)
        String icon=LauncherIcons.get(this);
        builder.setColor(Color.parseColor(icon.equals("forest")?"#CBF595":icon.equals("mint")?"#555F48":icon.equals("ivory")?"#DADCD6":"#A82D65"));
        
        return builder.build();
    }
    private void updateNotification() { ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(1, notification()); }
    private JSONArray systemQueue;
    private android.media.MediaDescription description(JSONObject song){
        android.media.MediaDescription.Builder item=new android.media.MediaDescription.Builder().setMediaId(song.optString("id"))
            .setTitle(song.optString("title")).setSubtitle(song.optString("artist"));
        String cover=song.optString("cover");if(cover.startsWith("https://"))item.setIconUri(android.net.Uri.parse(cover));
        return item.build();
    }
    private void playMediaId(String id){
        if(id==null||id.length()>256)return;
        JSONArray items=surfaceState==null||surfaceState.optJSONObject("track")==null?null:surfaceState.optJSONArray("queue");
        if(items==null)return;
        for(int index=0;index<items.length();index++){
            JSONObject song=items.optJSONObject(index);
            if(song!=null&&id.equals(song.optString("id")))try{
                JSONObject payload=new JSONObject(song.toString());payload.put("queue",items).put("shuffle",shuffle).put("repeat",repeat);
                CineConnect.get(this).play(payload.toString());return;
            }catch(Exception unavailable){return;}
        }
    }
    @Override public BrowserRoot onGetRoot(String packageName,int uid,Bundle hints){
        try{
            String[] names=getPackageManager().getPackagesForUid(uid);
            if(names==null||!java.util.Arrays.asList(names).contains(packageName))return null;
            android.content.pm.ApplicationInfo client=getPackageManager().getApplicationInfo(packageName,0);
            boolean trusted=uid==android.os.Process.myUid()||uid==android.os.Process.SYSTEM_UID
                ||(client.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
            if(!trusted&&Build.VERSION.SDK_INT>=28){android.media.session.MediaSessionManager manager=getSystemService(android.media.session.MediaSessionManager.class);
                trusted=manager!=null&&manager.isTrustedForMediaControl(new android.media.session.MediaSessionManager.RemoteUserInfo(packageName,-1,uid));}
            return trusted?new BrowserRoot("current",null):null;
        }catch(Exception denied){return null;}
    }
    @Override public void onLoadChildren(String parent,Result<java.util.List<android.media.browse.MediaBrowser.MediaItem>> result){
        java.util.List<android.media.browse.MediaBrowser.MediaItem> rows=new java.util.ArrayList<>();
        JSONArray items=surfaceState==null||surfaceState.optJSONObject("track")==null?null:surfaceState.optJSONArray("queue");
        if("current".equals(parent)&&items!=null)for(int index=0;index<Math.min(200,items.length());index++){
            JSONObject song=items.optJSONObject(index);if(song!=null)rows.add(new android.media.browse.MediaBrowser.MediaItem(description(song),android.media.browse.MediaBrowser.MediaItem.FLAG_PLAYABLE));
        }
        result.sendResult(rows);
    }
    @Override public IBinder onBind(Intent intent) { return super.onBind(intent); }
    @Override public void onDestroy() {
        cancelTvRecovery();
        generation++;djIntroPending=false;DjSpeech.stopIfActive(); cancelLoad(); cancelSleepFade(); cancelCrossfade(); cancelPreload(); handler.removeCallbacksAndMessages(null); loader.shutdownNow(); lookaheadLoader.shutdownNow();
        releaseEqualizer(); if (player != null) player.release(); audio.abandonAudioFocusRequest(focus); session.release();
        if (audioDeviceCallback != null) audio.unregisterAudioDeviceCallback(audioDeviceCallback);
        unregisterReceiver(noisy); instance = null; MusicWidgetProvider.updateAll(this); super.onDestroy();
    }
    private static class MemoryAudio extends MediaDataSource {
        private byte[] bytes;
        MemoryAudio(byte[] bytes) { this.bytes = bytes; }
        @Override public synchronized int readAt(long position, byte[] buffer, int offset, int size) {
            if (bytes == null || position >= bytes.length) return -1;
            if (position < 0) return -1;
            int count = Math.min(size, bytes.length - (int)position); System.arraycopy(bytes, (int)position, buffer, offset, count); return count;
        }
        @Override public synchronized long getSize() { return bytes == null ? 0 : bytes.length; }
        @Override public synchronized void close() { if (bytes != null) Arrays.fill(bytes, (byte)0); bytes = null; }
    }
}
