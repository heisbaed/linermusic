package com.heisbaed.cinemusic;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Presentation labels only; recording IDs and real version names are preserved. */
final class MediaTitles {
    private static final String WORDS="(?:(?:official|full|new|latest|hq|hd|uhd|4k|8k|1080p|720p|music|songs?|lyrics?|lyrical|animated|animation|visuali[sz]er|audio|video|20\\d{2})\\s*)+";
    private static final Pattern LABEL=Pattern.compile("^"+WORDS+"$",Pattern.CASE_INSENSITIVE);
    private static final Pattern MEDIA=Pattern.compile("audio|video|lyric|visuali[sz]er",Pattern.CASE_INSENSITIVE);
    private static final Pattern GROUP=Pattern.compile("\\(([^()]*)\\)|\\[([^\\[\\]]*)\\]");
    private static final Pattern TRAILER=Pattern.compile("(\\s*[-–—|:]\\s*|\\s+)("+WORDS+")(?=\\s*(?:$|(?:feat\\.?|ft\\.?)\\s))",Pattern.CASE_INSENSITIVE);
    private static boolean label(String value){return LABEL.matcher(value.trim()).matches()&&MEDIA.matcher(value).find();}
    static String song(JSONObject song){return song==null?"":display(song.optString("title"),song.optString("artist"));}
    static String display(String title,String artist){
        StringBuffer clean=new StringBuffer();Matcher groups=GROUP.matcher(title);
        while(groups.find()){String value=groups.group(1)==null?groups.group(2):groups.group(1);groups.appendReplacement(clean,Matcher.quoteReplacement(label(value)?"":groups.group()));}groups.appendTail(clean);
        StringBuffer result=new StringBuffer();Matcher tail=TRAILER.matcher(clean.toString());
        while(tail.find()){String value=tail.group(2).trim();boolean plain=value.matches("(?i)video|audio|lyrics?");boolean delimiter=tail.group(1).matches(".*[-–—|:].*");tail.appendReplacement(result,Matcher.quoteReplacement(label(value)&&(!plain||delimiter)?" ":tail.group()));}tail.appendTail(result);
        String text=result.toString().replaceAll("\\s+"," ").replaceAll("\\s*[-–—|:]\\s*$","").trim();
        String prefix=artist.split(",")[0].trim();if(!prefix.isEmpty()&&text.regionMatches(true,0,prefix,0,prefix.length())){String rest=text.substring(prefix.length());if(rest.matches("^\\s*[-–—|]\\s*\\S.*"))text=rest.replaceFirst("^\\s*[-–—|]\\s*","");}
        Matcher divider=Pattern.compile("\\s+[-–—|]\\s+").matcher(text);
        if(!prefix.isEmpty()&&divider.find()){
            String owner=RecordingAlternatives.normalize(prefix).replace(" ","");
            String group=text.substring(0,divider.start()).split("(?i),|\\s+(?:ft\\.?|feat\\.?|featuring|x|and)\\s+",2)[0];
            if(owner.length()>=3&&RecordingAlternatives.normalize(group).replace(" ","").equals(owner))return text.substring(divider.end());
            for(String credit:text.substring(0,divider.start()).split("(?i),|&|\\s+(?:ft\\.?|feat\\.?|featuring|x|and)\\s+")){
                if(owner.length()>=3&&RecordingAlternatives.normalize(credit).replace(" ","").equals(owner)){text=text.substring(divider.end());break;}
            }
        }
        return text.isEmpty()?title:text;
    }
}
