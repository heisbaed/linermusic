import type { SearchResult, SearchType } from '@/shared/contracts';
import { searchRaw, type InnertubeSearchFilter } from '@/shared/media/innertube/innertubeSearch';
import { searchArtistVideos } from '@/shared/media/innertube/innertubeVideoSearch';
import { cleanSongResults, focusedSongQuery, hasOfficialMatch, searchText,isRecommendedRecording,inferredRecordingLookup } from './catalogQuality';
import { musicQuery } from './searchIntent';
import { artistSearchNames } from './artistAliases';
import { MUSIC_GENRES } from './musicPreferences';
import { editorialCollections } from './editorialCollections';
import { innertubeCatalog } from '@/shared/media/innertube/innertubeCatalog';

export async function searchMusicCatalog(query: string, type: SearchType = 'all', signal?: AbortSignal, onPartial?: (items: SearchResult[]) => void): Promise<SearchResult[]> {
  const intent=musicQuery(query),value=intent.catalogQuery;
  const artistNames=new Set<string>(intent.artist?[searchText(intent.artist)]:[]);
  if (signal?.aborted) throw new DOMException('Search cancelled', 'AbortError');
  if (!value) return [];
  const genre=MUSIC_GENRES.find(genre=>[genre.label,genre.id].some(name=>searchText(name)===searchText(value)));
  if(genre){
    const controller=new AbortController(),abort=()=>controller.abort();signal?.addEventListener('abort',abort,{once:true});
    const timer=setTimeout(abort,10000);
    try{
      const lists=await editorialCollections(genre.label,controller.signal);
      if(signal?.aborted)throw new DOMException('Search cancelled','AbortError');
      if(type==='playlist')return lists;
      if(type==='all')onPartial?.(lists);
      const replies=await Promise.allSettled(lists.slice(0,2).map(list=>innertubeCatalog.getPlaylist(list.id,controller.signal)));
      if(signal?.aborted)throw new DOMException('Search cancelled','AbortError');
      const tracks=[...new Map(replies.flatMap(reply=>reply.status==='fulfilled'?reply.value.tracks:[]).filter(track=>isRecommendedRecording(track)).map(track=>[track.id,{...track,type:'track' as const}])).values()];
      if(type==='artist')return [...new Map(tracks.flatMap(track=>track.artists.filter(artist=>artist.kind!=='uploader'&&artist.id!=='unknown').map(artist=>[artist.id,{type:'artist' as const,id:artist.id,name:artist.name}] as const))).values()];
      if(type==='album')return [...new Map(tracks.flatMap(track=>track.album?.id?[[track.album.id,{type:'album' as const,id:track.album.id,title:track.album.title,artists:track.artists,cover:track.cover}] as const]:[])).values()];
      if(type==='all')return [...lists,...tracks];
      return tracks;
    }finally{clearTimeout(timer);signal?.removeEventListener('abort',abort);controller.abort();}
  }
  // Mixed search supplies top hits/corrected queries that are sometimes absent
  // from Songs. Typed requests give each filter a complete first result page.
  const types: (InnertubeSearchFilter | 'web' | undefined)[] = type === 'all'
    ? [undefined, 'track', 'video', 'web']
    : type === 'track' ? [undefined, 'track', 'video', 'web'] : [undefined, type];
  const batches = new Map<number, SearchResult[]>();
  const partial = () => {
    const songIds = new Set((batches.get(types.indexOf('track')) || []).filter(item => item.type === 'track').map(item => item.id));
    const rows = [...batches.entries()].sort(([a],[b]) => a-b).flatMap(([,rows]) => rows).filter(item => type === 'all' || item.type === type);
    return cleanSongResults(rows, value, songIds,artistNames);
  };
  const responses = await Promise.allSettled(types.map(async (kind,index) => {
    const rows = kind==='web' ? await searchArtistVideos(value,signal) : await searchRaw(value, kind, signal);
    if (!signal?.aborted) { batches.set(index,rows); onPartial?.(partial()); }
    return rows;
  }));
  if (signal?.aborted) throw new DOMException('Search cancelled', 'AbortError');
  if (responses.every(result => result.status === 'rejected')) throw (responses[0] as PromiseRejectedResult).reason;
  const songIds = new Set<string>();
  const items = responses.flatMap((result, index) => {
    if (result.status !== 'fulfilled') return [];
    if (types[index] === 'track') for (const item of result.value) if (item.type === 'track') songIds.add(item.id);
    return result.value.filter(item => (types[index] === undefined || item.type === (types[index] === 'video'||types[index]==='web' ? 'track' : types[index]))
      && (type === 'all' || item.type === type));
  });
  let result=cleanSongResults(items,value,songIds,artistNames);
  if((type==='all'||type==='track')&&intent.artist&&intent.title&&!hasOfficialMatch(result,value,artistNames)){
    const names=await artistSearchNames(intent.artist,signal);
    names.forEach(name=>artistNames.add(searchText(name)));
    const alternate=names.find(name=>searchText(name)!==searchText(intent.artist!));
    if(alternate){
      const text=intent.title+' '+alternate;
      const extra=await Promise.allSettled([searchRaw(text,'track',signal),searchArtistVideos(text,signal)]);
      if(signal?.aborted)throw new DOMException('Search cancelled','AbortError');
      extra.forEach((reply,index)=>{if(reply.status==='fulfilled'){items.push(...reply.value);if(index===0)reply.value.forEach(item=>{if(item.type==='track')songIds.add(item.id);});}});
      result=cleanSongResults(items,value,songIds,artistNames);onPartial?.(result);
    }
  }
  // Legacy artist names and renamed channels can suppress the original in a
  // full-name query. A bounded title lookup retrieves candidates without
  // inventing an artist alias or hardcoding any recording IDs.
  const inferred=inferredRecordingLookup(result,value);
  inferred?.owners.forEach(name=>artistNames.add(name));
  const title=inferred?.title||focusedSongQuery(result,value,artistNames);
  if((type==='all'||type==='track')&&title&&title!==value.toLocaleLowerCase()&&!hasOfficialMatch(result,value,artistNames)){
    const lookups=inferred?['"'+title+'" '+inferred.owners[0],'"'+title+'"']:['"'+title+'"'];
    const replies=await Promise.allSettled(lookups.map(query=>searchArtistVideos(query,signal)));
    const extra=replies.flatMap(reply=>reply.status==='fulfilled'?reply.value:[]);
    if(signal?.aborted)throw new DOMException('Search cancelled','AbortError');
    result=cleanSongResults([...result,...extra],value,songIds,artistNames);
    onPartial?.(result);
  }
  return result;
}
