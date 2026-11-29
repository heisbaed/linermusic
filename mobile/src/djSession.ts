import type { MixStyle,Song } from './types';
import {defaultDjMix,mixSongOptions,conciseDjIntro,talkInterval,type DjMixSettings} from './djMixSettings';
import type { DjSet } from './djEngine';
export function withoutDjSession(song:Song):Song{const {djVoiceName,djDeck,djAutoTempo,djPhrase,djBass,djLevel,djHarmonic,djVocalSafe,djTempoLimit,djTalkEvery,djIndex,djJourney,djVocalWindows,djSession,djIntro,djNarrationId,djLanguage,djVoice,djVoiceVolume,djCommentary,djCrossfadeSeconds,djMixStyle,djMood,djGenre,djRequest,...track}=song;return track;}
export function djSessionSongs(set:DjSet,voice:boolean,commentary:boolean,session:string=crypto.randomUUID(),crossfadeSeconds=4,style:MixStyle='smooth',volume=1,settings:DjMixSettings=defaultDjMix,voiceName=''):Song[]{
  return set.songs.map((song,index)=>{
    const intro=set.introductions?.[song.id]||(index===0?set.intro:set.language==='sw'?`Tuendelee na ${song.title}, ya ${song.artist}.`:`Next, ${song.title} by ${song.artist}.`);
    return {...song,...mixSongOptions(settings),djVoiceName:voiceName||undefined,djIndex:index,djSession:session,djVoice:voice,djVoiceVolume:Math.max(.1,Math.min(1,volume)),djCommentary:commentary,djMood:set.mood,djGenre:set.genre,djRequest:set.request,djMixStyle:style,djCrossfadeSeconds:Math.max(0,Math.min(20,crossfadeSeconds)),djLanguage:set.language||'en',djNarrationId:session+':'+song.id,
      djIntro:voice&&(index===0||commentary&&talkInterval(settings.talk)>0&&index%talkInterval(settings.talk)===0)?conciseDjIntro(intro):undefined};
  });
}
export function djContinuation(songs:Song[],seed:Song,commentary:boolean):Song[]{
  if(!seed.djSession)return songs;
  return songs.map((song,index)=>({...song,djVoiceName:seed.djVoiceName,djAutoTempo:seed.djAutoTempo,djPhrase:seed.djPhrase,djBass:seed.djBass,djLevel:seed.djLevel,djHarmonic:seed.djHarmonic,djVocalSafe:seed.djVocalSafe,djTempoLimit:seed.djTempoLimit,djTalkEvery:seed.djTalkEvery,djJourney:seed.djJourney,djIndex:(seed.djIndex??0)+1+index,djSession:seed.djSession,djVoice:seed.djVoice,djVoiceVolume:seed.djVoiceVolume,djCommentary:seed.djCommentary,djMood:seed.djMood,djGenre:seed.djGenre,djRequest:seed.djRequest,djMixStyle:seed.djMixStyle,djCrossfadeSeconds:seed.djCrossfadeSeconds,djLanguage:seed.djLanguage,djNarrationId:seed.djSession+':'+song.id,
    djIntro:seed.djVoice&&seed.djCommentary&&commentary&&(seed.djTalkEvery??4)>0&&((seed.djIndex??0)+1+index)%(seed.djTalkEvery??4)===0?(seed.djLanguage==='sw'?`Sasa, ${song.title}, ya ${song.artist}.`:`Let's keep going with ${song.title} by ${song.artist}.`):undefined}));
}
