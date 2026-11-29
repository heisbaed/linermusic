import {djEdition,variedDjPool} from './djVariety';
import {unavailableSongs} from './unavailableSongs';
import { innertubeCatalog } from '@/shared/media/innertube/innertubeCatalog';
import { searchRaw } from '@/shared/media/innertube/innertubeSearch';
import type { Track } from '@/shared/contracts';
import { displaySongTitle, isRecommendedRecording, relatedSongs, searchText } from './catalogQuality';
import { deduplicatePlaylist, isHidden, personalizeSongs, type HiddenMusic, type RadioMode } from './smartFeatures';
import { genreEvidence } from './musicMetadata';
import { loadSaved, save } from './library';
import { djIntent } from './djIntent';
import { editorialCollections,isEditorialCollection } from './editorialCollections';
import { searchMusicCatalog } from './musicSearch';
import type { Song } from './types';

export interface DjSet { songs:Song[];intro:string;reason:string;request:string;ai:boolean;createdAt:number;language?:'en'|'sw';revision?:number;notice?:string;refining?:boolean;introductions?:Record<string,string>;mood?:string;genre?:string;moodEvidence?:Record<string,{emotion:string;energy:string;reason:string}> }
export interface DjInput { request:string;language:'en'|'sw';mode:RadioMode;ai:boolean;seed?:Song;owner:string;favorites:Song[];recent:Song[];hidden:HiddenMusic;signal:AbortSignal;progress:(value:string)=>void;onRefined?:(set:DjSet)=>void;preferredGenres?:string[] }
const songFrom=(track:Track):Song=>({id:track.id,alternateIds:track.alternateIds,title:displaySongTitle(track.title,track.artists[0]?.name||''),artist:track.artists.map(artist=>artist.name).join(', '),artistId:track.artists[0]?.id,albumId:track.album?.id,cover:track.cover?.url,videoSource:track.source==='youtube'||['MUSIC_VIDEO_TYPE_OMV','MUSIC_VIDEO_TYPE_UGC'].includes(track.musicVideoType||''),durationMs:track.durationMs});
export const djRecording=isRecommendedRecording;

export async function bounded<T>(parent:AbortSignal,milliseconds:number,run:(signal:AbortSignal)=>Promise<T>):Promise<T>{
  const controller=new AbortController(),abort=()=>controller.abort();
  parent.addEventListener('abort',abort,{once:true});if(parent.aborted)abort();
  let timer:ReturnType<typeof setTimeout>;
  const deadline=new Promise<never>((_,reject)=>{timer=setTimeout(()=>{abort();reject(new Error('Music lookup timed out. Please try again.'));},milliseconds);});
  try{const result=await Promise.race([run(controller.signal),deadline]);if(parent.aborted)throw new DOMException('Cancelled','AbortError');return result;}finally{clearTimeout(timer!);parent.removeEventListener('abort',abort);controller.abort();}
}
export async function createDjSet(input:DjInput):Promise<DjSet>{
  const {request,seed,language,mode,signal}=input;
  if(signal.aborted)throw new DOMException('Cancelled','AbortError');
  const raw=request.trim()||[seed?.title,seed?.artist].filter(Boolean).join(' ');
  if(!raw)throw new Error('Choose a song, artist, genre or mood.');
  const intent=djIntent(raw),edition=djEdition(input.owner,raw);
  if(input.ai&&intent.mood){const {createSemanticDjSet}=await import('./djSemantic');return bounded(signal,26000,task=>createSemanticDjSet({...input,signal:task},intent));}
  let moodNeedsCuration=false;
  input.progress(language==='sw'?'Ninachagua nyimbo…':'Choosing songs…');
  // A genre request retrieves actual tracks from matching music collections.
  // Preference words such as "discoveries" are never recording-title queries.
  const collections=bounded(signal,9000,async task=>{
    if(!intent.broad)return [] as Track[];
    const [moodLists,genreLists]=await Promise.all([
      intent.mood?editorialCollections(intent.mood,task,100).catch(()=>[]):[],
      intent.genre?editorialCollections(intent.genre,task).catch(()=>[]):[],
    ]);
    const matchingMood=intent.genre?moodLists.filter(item=>searchText(item.title).includes(searchText(intent.genre))):moodLists;
    const official=matchingMood.length?matchingMood:genreLists.length?genreLists:!intent.mood&&intent.category?await editorialCollections(intent.category,task).catch(()=>[]):[];
    moodNeedsCuration=!!intent.genre&&!!intent.mood&&!matchingMood.length;
    if(official.length){
      const replies=await Promise.allSettled(Array.from({length:Math.min(2,official.length)},(_,i)=>official[(i+edition-1)%official.length]).map(item=>innertubeCatalog.getPlaylist(item.id,task)));
      const lists=replies.flatMap(reply=>reply.status==='fulfilled'?[reply.value.tracks]:[]);
      return Array.from({length:Math.max(0,...lists.map(list=>list.length))},(_,at)=>lists.flatMap(list=>list[at]?[list[at]]:[])).flat();
    }
    const result=await searchRaw(intent.query,'playlist',task);
    const lists=result.filter(item=>item.type==='playlist'&&isEditorialCollection(item)&&(!intent.genre||searchText(item.title).includes(searchText(intent.genre))));
    const replies=await Promise.allSettled(Array.from({length:Math.min(2,lists.length)},(_,i)=>lists[(i+edition-1)%lists.length]).map(item=>innertubeCatalog.getPlaylist(item.id,task)));
    return replies.flatMap(reply=>reply.status==='fulfilled'?reply.value.tracks:[]);
  }).catch(()=>[] as Track[]);
  let partial:Track[]=[];
  const direct=intent.broad||intent.relative||seed&&!request.trim()?Promise.resolve([] as Track[]):bounded(signal,7000,async task=>{
    const rows=await searchMusicCatalog(intent.query,'track',task,rows=>{partial=rows.flatMap(item=>item.type==='track'?[item]:[]);});
    return rows.flatMap(item=>item.type==='track'?[item]:[]);
  }).catch(()=>partial);
  const [listed,found]=await Promise.all([collections,direct]);
  if(signal.aborted)throw new DOMException('Cancelled','AbortError');
  const qualifiedDirect=found.filter(track=>djRecording(track,intent.longMix));
  const anchor=qualifiedDirect[0]?songFrom(qualifiedDirect[0]):!request.trim()||intent.relative?seed:undefined;
  // Search identifies one recording. Its radio supplies the listening context;
  // other songs with matching title words must never become the DJ queue.
  let tracks=intent.broad?listed:qualifiedDirect.slice(0,1);
  if(!intent.broad&&anchor){
    const radio=await bounded(signal,4500,task=>innertubeCatalog.getRadio(anchor.id,{signal:task,k:40})).catch(()=>null);
    if(radio)tracks=[...tracks,...relatedSongs(radio.items,[anchor])];
  }
  if(!tracks.length&&!intent.broad)tracks=listed;
  const skipped=loadSaved<string[]>('skipped:'+input.owner,[]),previous=loadSaved<string[]>('dj-played:'+input.owner,[]);
  const served=loadSaved<Array<Pick<Song,'id'|'title'|'artist'>>>('dj-served:'+input.owner,[]);
  const heard=new Set([...previous,...served.map(song=>song.id),...input.recent.map(song=>song.id)]);
  const unavailable=unavailableSongs(input.owner);
  const candidates=deduplicatePlaylist(tracks.filter(track=>djRecording(track,intent.longMix)).map(songFrom),true).filter(song=>{
    if(unavailable.has(song.id)||isHidden(song,input.hidden)||skipped.includes(song.id))return false;
    const evidence=genreEvidence(song);
    return !intent.genre||evidence.source!=='recording'||!evidence.genres.length||evidence.genres.some(genre=>searchText(genre)===searchText(intent.genre));
  });
  const ranked=personalizeSongs(candidates,input.favorites,input.recent,input.hidden,mode,skipped,intent.broad?undefined:anchor);
  const fresh=ranked.filter(song=>!heard.has(song.id));
  const eligible=mode==='discover'&&fresh.length>=3?fresh:ranked;
  const rotating=variedDjPool(eligible,served,edition,40);
  const pool=!intent.broad&&anchor?[anchor,...rotating.filter(song=>song.id!==anchor.id)].slice(0,40):rotating;
  if(pool.length<3)throw new Error('I couldn’t find enough matching songs. Try another artist or a broader music request.');
  const songs=pool.slice(0,16),first=songs[0];
  const intro=language==='sw'?`Tuanze na ${first.title}, ya ${first.artist}.`:`Let's start with ${first.title} by ${first.artist}.`;
  const initial:DjSet={songs,intro,reason:intent.genre?intent.query:raw,request:raw,ai:false,createdAt:Date.now(),language,revision:5,refining:input.ai};
  async function refine():Promise<DjSet>{
    try{
      const {curateDj}=await import('./djAi');
      const selected=await bounded(signal,12000,task=>curateDj(raw,pool,language,mode,task,!moodNeedsCuration));
      if(selected.ids.length<3){if(moodNeedsCuration)throw new Error('I couldn’t match that mood and genre. Try a broader request.');return {...initial,refining:false,notice:'AI returned too few songs. Your matching radio selection is ready.'};}
      const byId=new Map(pool.map(song=>[song.id,song]));
      const chosen=selected.ids.map(id=>byId.get(id)!).filter(Boolean);
      const ordered=(moodNeedsCuration?chosen:[first,...chosen.filter(song=>song.id!==first.id)]).slice(0,16);
      const host=selected.intro&&!/\b(soundscape|journey|candidate|metadata|emerging|curated|captivating|provided)\b/i.test(selected.intro)?selected.intro:intro;
      return {...initial,songs:ordered,intro:host,ai:true,refining:false,introductions:selected.introductions};
    }catch(error){if(signal.aborted)throw new DOMException('Cancelled','AbortError');if(moodNeedsCuration)throw error;return {...initial,refining:false,notice:error instanceof Error?error.message:'AI was unavailable. Your radio selection is ready.'};}
  }
  if(!input.ai){if(moodNeedsCuration)throw new Error('The catalog has no collection for that mood and genre. Enable AI selection or try a broader request.');return {...initial,refining:false};}
  if(input.onRefined&&!moodNeedsCuration){void refine().then(result=>{if(!signal.aborted)input.onRefined?.(result);}).catch(()=>{});return initial;}
  input.progress(language==='sw'?'Ninaandaa utangulizi…':'Preparing your introduction…');
  return refine();
}
export function rememberDjSet(owner:string,set:DjSet){save('dj-set:'+owner,set);const seen=loadSaved<Song[]>('dj-served:'+owner,[]);save('dj-served:'+owner,[...set.songs,...seen.filter(song=>!set.songs.some(next=>next.id===song.id))].map(({id,title,artist})=>({id,title,artist})).slice(0,120));}
