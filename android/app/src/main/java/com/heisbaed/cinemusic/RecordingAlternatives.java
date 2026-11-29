package com.heisbaed.cinemusic;

import org.json.*;
import java.text.Normalizer;
import java.util.*;

/** Conservative same-recording matches, never a title-only cover substitution. */
final class RecordingAlternatives {
    static final class Candidate {
        final String id;final int score;
        Candidate(String id,int score){this.id=id;this.score=score;}
    }
    static String normalize(String value){return Normalizer.normalize(value,Normalizer.Form.NFKD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
    private static String title(String value,String artist){
        String cleaned=MediaTitles.display(value,artist).replaceAll("(?i)[\\[(](?:official\\s+)?(?:music\\s+)?(?:video|audio|lyrics?|visuali[sz]er|hd|4k)[\\])]","");
        cleaned=normalize(cleaned);String owner=normalize(artist);
        if(!owner.isEmpty()&&cleaned.startsWith(owner+" "))cleaned=cleaned.substring(owner.length()).trim();
        return cleaned.replaceAll("\\s+", " ").trim();
    }
    private static long duration(String value){try{String[] parts=value.split(":");long seconds=0;for(String part:parts)seconds=seconds*60+Long.parseLong(part);return seconds*1000;}catch(Exception ignored){return 0;}}
    static List<String> parse(JSONObject response,JSONObject wanted){
        List<Candidate> candidates=new ArrayList<>();Set<String> seen=new HashSet<>();ArrayDeque<Object> nodes=new ArrayDeque<>();nodes.add(response);int visited=0;
        while(!nodes.isEmpty()&&visited++<16000){Object node=nodes.removeFirst();if(node instanceof JSONArray){JSONArray array=(JSONArray)node;for(int i=0;i<array.length();i++){Object child=array.opt(i);if(child instanceof JSONObject||child instanceof JSONArray)nodes.add(child);}continue;}if(!(node instanceof JSONObject))continue;
            JSONObject object=(JSONObject)node,row=object.optJSONObject("musicResponsiveListItemRenderer");
            if(row!=null){Candidate candidate=match(row,wanted);if(candidate!=null&&seen.add(candidate.id))candidates.add(candidate);}
            Iterator<String> keys=object.keys();while(keys.hasNext()){Object child=object.opt(keys.next());if(child instanceof JSONObject||child instanceof JSONArray)nodes.add(child);}
        }
        candidates.sort(Comparator.comparingInt(c->-c.score));List<String> result=new ArrayList<>();for(Candidate candidate:candidates){result.add(candidate.id);if(result.size()==3)break;}return result;
    }
    static Candidate match(JSONObject row,JSONObject wanted){
        JSONObject item=row.optJSONObject("playlistItemData");String id=item==null?"":item.optString("videoId");if(!id.matches("[a-zA-Z0-9_-]{11}")||id.equals(wanted.optString("id")))return null;
        JSONArray columns=row.optJSONArray("flexColumns");if(columns==null||columns.length()<2)return null;
        List<JSONObject> titleRuns=runs(columns.optJSONObject(0));if(titleRuns.isEmpty())return null;
        StringBuilder name=new StringBuilder();for(JSONObject run:titleRuns)name.append(run.optString("text"));
        String artist=wanted.optString("artist"),expected=title(wanted.optString("title"),artist),actual=title(name.toString(),artist);
        if(expected.length()<2||!expected.equals(actual))return null;
        // Versions are musically different even when the visible base title matches.
        String version="(?i)\\b(?:cover|karaoke|instrumental|remix|live|acoustic|sped|slowed|reaction|tribute)\\b";
        if(java.util.regex.Pattern.compile(version).matcher(name).find()&&!java.util.regex.Pattern.compile(version).matcher(wanted.optString("title")).find())return null;
        boolean artistMatch=false,idMatch=false;long length=0;
        String expectedArtist=normalize(artist).replaceFirst(" topic$","");
        for(int column=1;column<columns.length();column++)for(JSONObject run:runs(columns.optJSONObject(column))){String text=run.optString("text");if(text.matches("\\d{1,2}:\\d{2}(?::\\d{2})?"))length=duration(text);JSONObject endpoint=run.optJSONObject("navigationEndpoint"),browse=endpoint==null?null:endpoint.optJSONObject("browseEndpoint");String browseId=browse==null?"":browse.optString("browseId");
            if(!browseId.startsWith("UC"))continue;
            String found=normalize(text).replaceFirst(" topic$","");if(found.equals(expectedArtist))artistMatch=true;
            if(!wanted.optString("artistId").isEmpty()&&wanted.optString("artistId").equals(browseId))idMatch=true;
        }
        if(!artistMatch&&!idMatch)return null;
        long expectedLength=wanted.optLong("durationMs");if(expectedLength<=0||length<=0||Math.abs(length-expectedLength)>Math.min(5000,expectedLength*.025))return null;
        String json=row.toString();boolean audio=json.contains("MUSIC_VIDEO_TYPE_ATV"),video=json.contains("MUSIC_VIDEO_TYPE_OMV");if(!audio&&!video)return null;
        return new Candidate(id,(audio?20:10)+(idMatch?5:0));
    }
    private static List<JSONObject> runs(JSONObject column){
        JSONObject renderer=column==null?null:column.optJSONObject("musicResponsiveListItemFlexColumnRenderer"),text=renderer==null?null:renderer.optJSONObject("text");JSONArray runs=text==null?null:text.optJSONArray("runs");List<JSONObject> result=new ArrayList<>();if(runs!=null)for(int i=0;i<runs.length();i++)if(runs.optJSONObject(i)!=null)result.add(runs.optJSONObject(i));return result;
    }
}
