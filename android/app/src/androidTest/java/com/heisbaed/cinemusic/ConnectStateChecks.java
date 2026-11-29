package com.heisbaed.cinemusic;

import android.content.Context;
import java.lang.reflect.Method;
import org.json.JSONObject;

/** Protect startup against absent mixing fields and old Connect sessions. */
final class ConnectStateChecks {
    static void verify(Context context) throws Exception {
        CineConnect connect=CineConnect.get(context);
        Method stateFor=CineConnect.class.getDeclaredMethod("stateFor",JSONObject.class,String.class,String.class);
        stateFor.setAccessible(true);
        JSONObject plain=new JSONObject().put("track",new JSONObject().put("id","catalog-track"));
        JSONObject state=(JSONObject)stateFor.invoke(connect,plain,"test-device","test-epoch");
        if(state.getDouble("mixProgress")!=0 || new JSONObject(state.toString()).getDouble("mixProgress")!=0)
            throw new AssertionError("A new session must serialize a finite zero crossfade position");
        plain.put("mixProgress",.625).put("mixing",true);
        state=(JSONObject)stateFor.invoke(connect,plain,"test-device","test-epoch");
        if(state.getDouble("mixProgress")!=.625)throw new AssertionError("Active mix position was lost");
        Method accepted=CineConnect.class.getDeclaredMethod("playbackAction",String.class);accepted.setAccessible(true);
        for(String action:new String[]{"cue","cuenext","mixposition","mixresume","mixstyle","setcrossfade","djvoice","djvolume"})
            if(!Boolean.TRUE.equals(accepted.invoke(null,action)))throw new AssertionError("Deck action not routed: "+action);
        if(Boolean.TRUE.equals(accepted.invoke(null,"unsupported")))throw new AssertionError("Unknown action accepted");
    }
}
