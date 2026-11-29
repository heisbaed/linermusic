import type {Track} from '@/shared/contracts';
import {unavailableSongs} from './unavailableSongs';
import {searchRaw} from '@/shared/media/innertube/innertubeSearch';
import {searchArtistVideos} from '@/shared/media/innertube/innertubeVideoSearch';
import {displaySongTitle,isRecommendedRecording,recordingTitle,searchText} from './catalogQuality';
import {deduplicatePlaylist,isHidden} from './smartFeatures';
import {fitsDjMood,moodIdentity,rejectedDjMood,type MoodPick} from './djMood';
import {loadSaved} from './library';
import {bounded,type DjInput,type DjSet} from './djEngine';
import type {DjIntent} from './djIntent';
import type {Song} from './types';
const artistKey=(name:string)=>searchText(name.replace(/\s*-\s*Topic$/i,'').split(/,|\s+(?:ft|feat)\.?\s+/i)[0]).replace(/\b(and|x)\b/g,' ').replace(/\s+/g,' ').trim();
export function matchesMoodRecording(track:Track,pick:Pick<MoodPick,'title'|'artist'>){return isRecommendedRecording(track)&&recordingTitle(displaySongTitle(track.title,track.artists[0]?.name))===recordingTitle(pick.title)&&track.artists.some(artist=>artistKey(artist.name)===artistKey(pick.artist));}
export async function createSemanticDjSet(input:DjInput,intent:DjIntent):Promise<DjSet>{
 const unavailable=unavailableSongs(input.owner);
 const rejected=rejectedDjMood(input.owner,intent.mood,intent.genre),blocked=new Set(rejected.map(moodIdentity));
 const served=loadSaved<Array<Pick<Song,'id'|'title'|'artist'>>>('dj-served:'+input.owner,[]);
 const {recommendDjMood,reviewDjMood}=await import('./djAi');
 input.progress(input.language==='sw'?'Ninatafuta hisia sahihi…':'Finding the right feeling…');
 const plan=await bounded(input.signal,12000,signal=>recommendDjMood(input.request,intent.genre,intent.mood,input.language,input.mode,signal,{favorites:input.favorites.slice(0,12),recent:[...input.recent,...served].slice(0,24),excluded:[...rejected,...served].slice(0,72),preferredGenres:input.preferredGenres||[]}));
 if(input.signal.aborted)throw new DOMException('Cancelled','AbortError');
 const recentIdentities=new Set(served.slice(0,24).map(moodIdentity));
 const picks=plan.songs.filter(pick=>!recentIdentities.has(moodIdentity(pick))&&fitsDjMood(pick,intent.mood)&&!blocked.has(moodIdentity({title:pick.title,artist:pick.artist})));
 if(picks.length<3)throw new Error('I couldn’t find enough songs that fit this mood. Try another request.');
 const controller=new AbortController(),abort=()=>controller.abort();input.signal.addEventListener('abort',abort,{once:true});
 const timer=setTimeout(abort,12000),resolved:Array<{at:number;song:Song;pick:MoodPick}>=[];let next=0;
 input.progress(input.language==='sw'?'Ninatafuta nyimbo halisi…':'Matching the recordings…');
 async function worker(){while(!controller.signal.aborted&&next<picks.length){const at=next++,pick=picks[at];try{
  let rows=await searchRaw(pick.title+' '+pick.artist,'track',controller.signal);
  let found=rows.find(item=>item.type==='track'&&!unavailable.has(item.id)&&item.musicVideoType==='MUSIC_VIDEO_TYPE_ATV'&&matchesMoodRecording(item,pick))||rows.find(item=>item.type==='track'&&!unavailable.has(item.id)&&matchesMoodRecording(item,pick));
  if(!found&&!controller.signal.aborted){rows=await searchArtistVideos(pick.title+' '+pick.artist,controller.signal);found=rows.find(item=>item.type==='track'&&!unavailable.has(item.id)&&matchesMoodRecording(item,pick));}
  if(found?.type==='track'){const song:Song={id:found.id,alternateIds:found.alternateIds,title:displaySongTitle(found.title,found.artists[0]?.name),artist:found.artists.map(a=>a.name).join(', '),artistId:found.artists[0]?.id,albumId:found.album?.id,cover:found.cover?.url,videoSource:found.source==='youtube'||['MUSIC_VIDEO_TYPE_OMV','MUSIC_VIDEO_TYPE_UGC'].includes(found.musicVideoType||''),durationMs:found.durationMs};if(!isHidden(song,input.hidden)&&!blocked.has(moodIdentity(song)))resolved.push({at,song,pick});}
 }catch{if(input.signal.aborted)throw new DOMException('Cancelled','AbortError');}}}
 try{await Promise.all([worker(),worker(),worker()]);}finally{clearTimeout(timer);controller.abort();input.signal.removeEventListener('abort',abort);}
 if(input.signal.aborted)throw new DOMException('Cancelled','AbortError');
 const matched=deduplicatePlaylist(resolved.sort((a,b)=>a.at-b.at).map(row=>row.song)).slice(0,12);
 if(matched.length<3)throw new Error('I couldn’t match enough original recordings for this mood. Your current music is unchanged. Try a broader request.');
 input.progress(input.language==='sw'?'Ninakagua hisia za nyimbo…':'Checking the mood of the recordings…');
 const reviews=await bounded(input.signal,10000,signal=>reviewDjMood(input.request,intent.genre,intent.mood,matched,signal));
 const songs=matched.filter(song=>reviews[song.id]&&fitsDjMood(reviews[song.id],intent.mood));
 if(songs.length<3)throw new Error('I couldn’t match enough original recordings for this mood. Your current music is unchanged. Try a broader request.');
 const first=songs[0],lead=plan.leadIn;
 const intro=input.language==='sw'?`${lead} Tuanze na ${first.title}, ya ${first.artist}.`:`${lead} First, ${first.title} by ${first.artist}.`;
 return {songs,intro:intro.slice(0,450),reason:[intent.mood,intent.genre].filter(Boolean).join(' · '),request:input.request,ai:true,createdAt:Date.now(),language:input.language,revision:5,mood:intent.mood,genre:intent.genre,moodEvidence:Object.fromEntries(songs.map(song=>{const pick=reviews[song.id];return [song.id,{emotion:pick.emotion,energy:pick.energy,reason:pick.reason}]})),refining:false};
}
