package com.heisbaed.cinemusic;

import org.json.*;
import java.io.IOException;
import java.util.List;

final class PlaybackRecoveryChecks {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static JSONObject column(JSONArray runs)throws Exception{return new JSONObject().put("musicResponsiveListItemFlexColumnRenderer",new JSONObject().put("text",new JSONObject().put("runs",runs)));}
    private static JSONObject row(String id,String title,String artist,long duration,String type)throws Exception{
        JSONObject owner=new JSONObject().put("text",artist).put("navigationEndpoint",new JSONObject().put("browseEndpoint",new JSONObject().put("browseId","UCtestartist")));
        return new JSONObject().put("playlistItemData",new JSONObject().put("videoId",id)).put("musicVideoType",type)
            .put("flexColumns",new JSONArray().put(column(new JSONArray().put(new JSONObject().put("text",title)))).put(column(new JSONArray().put(owner).put(new JSONObject().put("text",duration/60+":"+String.format(java.util.Locale.ROOT,"%02d",duration%60))))));
    }
    static void verify()throws Exception{
        BoundedAudioChecks.verify();
        check(CineConnect.resumeIntent(new JSONObject().put("status","playing")),"A restored playing session became paused");
        check(!CineConnect.resumeIntent(new JSONObject().put("status","paused")),"A restored paused session auto-played");
        check(!CineConnect.resumeIntent(new JSONObject().put("status","playing").put("resume",false)),"Explicit transfer pause was ignored");
        check(!StreamResolver.finalRestriction("UNPLAYABLE","This video is not available"),"A single client incorrectly vetoed all other playback routes");
        check(StreamResolver.finalRestriction("LOGIN_REQUIRED","This video is private"),"Private-source restrictions were ignored");

        JSONObject wanted=new JSONObject().put("id","ORIGINAL001").put("title","One More Night").put("artist","Test Artist").put("durationMs",200000);
        JSONObject audio=row("SAMEAUDIO01","One More Night","Test Artist",200,"MUSIC_VIDEO_TYPE_ATV");
        JSONObject video=row("SAMEVIDEO01","Test Artist - One More Night (Official Video)","Test Artist",202,"MUSIC_VIDEO_TYPE_OMV");
        check(RecordingAlternatives.match(audio,wanted)!=null,"Exact catalog audio was rejected");
        check(RecordingAlternatives.match(video,wanted)!=null,"Official same-recording video was rejected");
        check(RecordingAlternatives.match(row("WRONGART001","One More Night","Cover Artist",200,"MUSIC_VIDEO_TYPE_ATV"),wanted)==null,"Different artist was substituted");
        check(RecordingAlternatives.match(row("REMIXSONG01","One More Night (Remix)","Test Artist",200,"MUSIC_VIDEO_TYPE_ATV"),wanted)==null,"Remix was substituted");
        check(RecordingAlternatives.match(row("FAKEUPLOAD1","One More Night","Test Artist",200,"MUSIC_VIDEO_TYPE_UGC"),wanted)==null,"Unverified user upload was substituted");
        check(RecordingAlternatives.match(row("DIFFDURAT01","One More Night","Test Artist",240,"MUSIC_VIDEO_TYPE_ATV"),wanted)==null,"Different duration was substituted");
        check(RecordingAlternatives.match(row("NODURATION1","One More Night","Test Artist",0,"MUSIC_VIDEO_TYPE_ATV"),wanted)==null,"Unknown duration was accepted");
        List<String> ids=RecordingAlternatives.parse(new JSONObject().put("items",new JSONArray().put(new JSONObject().put("musicResponsiveListItemRenderer",video)).put(new JSONObject().put("musicResponsiveListItemRenderer",audio))),wanted);
        check(ids.size()==2&&ids.get(0).equals("SAMEAUDIO01"),"Audio recording was not preferred over video");
        check(PlaybackFailure.from(new IOException("Media3 error 2004; HTTP 403")).retryable,"Expired stream cannot recover");
        check(!PlaybackFailure.from(new IOException("YouTube blocked anonymous playback with a bot check")).retryable,"Source restriction would loop retries");
        check(!PlaybackFailure.from(new IOException("YouTube source unavailable (UNPLAYABLE)")).retryable,"Unavailable source would loop retries");
        check(PlaybackFailure.from(new java.net.SocketTimeoutException("read timed out")).retryable,"Temporary network failure cannot recover");
    }
}
