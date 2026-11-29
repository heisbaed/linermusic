import { useEffect, useRef, useState } from 'react';
import { useApp } from './AppContext';
import { TvCard, TvShelf } from './TvLayout';
import { Cover } from './ui';
import { Icon } from './Icons';
import { useDiscovery } from './discovery';
import { useHomeCollections } from './useHomeCollections';
import { innertubeCatalog } from '@/shared/media/innertube/innertubeCatalog';
import { displaySongTitle } from './catalogQuality';
import { homeGreeting } from './greeting';
import type { Song } from './types';
export function TvHomeScreen(){
  const app=useApp(),library=app.account.library;
  const [view,setView]=useState<'for-you'|'discover'|'recent'>('for-you'),[edition,setEdition]=useState(0),[starting,setStarting]=useState(false);
  const collections=useHomeCollections(edition),releases=useDiscovery(!app.activeRoute&&!app.playerVisible&&collections.items.length>0);
  const pending=useRef<AbortController|null>(null);useEffect(()=>()=>pending.current?.abort(),[]);
  const featured=collections.items[edition%Math.max(1,collections.items.length)];
  const name=(library.profile.name||app.account.user?.displayName||'').trim().split(/\s+/)[0];
  async function playFeature(){
    if(!featured||starting)return;
    const task=new AbortController();pending.current?.abort();pending.current=task;setStarting(true);
    try{
      const data=await innertubeCatalog.getPlaylist(featured.id,task.signal);
      const songs=data.tracks.map(track=>({id:track.id,title:displaySongTitle(track.title,track.artists[0]?.name),artist:track.artists.map(artist=>artist.name).join(', '),artistId:track.artists[0]?.id,cover:track.cover?.url,durationMs:track.durationMs}));
      if(!task.signal.aborted){if(songs.length)app.playback.playAll(songs,false,data.title);else app.toast('This playlist has no playable songs.');}
    }catch{if(!task.signal.aborted)app.toast('Could not open this playlist. Try again.');}finally{if(pending.current===task)setStarting(false);}
  }
  function songShelf(title:string,songs:Song[]){return !!songs.length&&<TvShelf title={title}>{songs.slice(0,14).map(song=><TvCard key={song.id} id={title+song.id} title={displaySongTitle(song.title,song.artist)} subtitle={song.artist} song={song} art={song.cover} action={()=>void app.playback.play(song,songs,title)}/>)}</TvShelf>;}
  return <section className="tv-page tv-home-studio" aria-label="Home">
    <div className="tv-studio-heading"><h1>{homeGreeting(new Date().getHours())}{name?', '+name:''}</h1><div className="tv-home-filters" aria-label="Home content">{(['for-you','discover','recent'] as const).map(value=><button className="tv-button" key={value} aria-pressed={view===value} onClick={()=>setView(value)}>{value==='for-you'?'For you':value==='discover'?'Discover':'Recent'}</button>)}<button className="tv-icon-button" aria-label="Refresh Home" disabled={!app.online||collections.loading} onClick={()=>setEdition(value=>value+1)}><Icon name="refresh" size={19}/></button></div></div>
    {view!=='recent'&&<>
      {featured&&<section className="tv-studio-feature"><div className="tv-studio-wash" aria-hidden="true" style={{backgroundImage:`url("${featured.cover?.url}")`}}/><div className="tv-studio-feature-copy"><small>{view==='discover'?'DISCOVER SOMETHING NEW':'YOUR NEXT SOUND'}</small><h2>{featured.title}</h2><p>{featured.author||'A new direction for today'}</p><div className="tv-actions"><button className="tv-button tv-primary" data-tv-key="featured" disabled={!app.online||starting} onClick={()=>void playFeature()}><Icon name="play" size={20}/>{starting?'Starting…':'Play'}</button><button className="tv-button" onClick={()=>app.openRoute({kind:'catalog',type:'playlist',id:featured.id})}>Open playlist<Icon name="chevron_right" size={18}/></button></div></div><button className="tv-studio-feature-art" aria-label={`Open ${featured.title}`} onClick={()=>app.openRoute({kind:'catalog',type:'playlist',id:featured.id})}><Cover large song={{title:featured.title,cover:featured.cover?.url}}/></button></section>}
      {!featured&&collections.loading&&<div className="tv-studio-loading" role="status"><span className="spinner"/>Finding your next sound…</div>}
      {!app.online&&<p role="status">Connect to stream music on TV.</p>}
      {collections.error&&<div className="tv-actions"><p role="status">{collections.error}</p><button className="tv-button" onClick={()=>setEdition(value=>value+1)}>Retry</button></div>}
      {view==='for-you'&&songShelf('Back in rotation',library.recent)}
      {!!collections.items.length&&<TvShelf title={view==='discover'?'A new direction':'Picked for you'}>{collections.items.filter(item=>item.id!==featured?.id).slice(0,10).map(item=><TvCard key={item.id} id={item.id} kind="playlist" title={item.title} subtitle={item.author||'Playlist'} art={item.cover?.url} action={()=>app.openRoute({kind:'catalog',type:'playlist',id:item.id})}/>)}</TvShelf>}
      {!!releases.items.length&&<TvShelf title="New releases">{releases.items.slice(0,12).map(album=><TvCard key={album.id} id={album.id} kind="album" title={album.title} subtitle={album.artists.map(artist=>artist.name).join(', ')} art={album.cover?.url} action={()=>app.openRoute({kind:'catalog',type:'album',id:album.id})}/>)}</TvShelf>}
      {view==='for-you'&&!!library.playlists.length&&<TvShelf title="Your playlists">{library.playlists.slice(0,12).map(playlist=><TvCard key={playlist.id} id={playlist.id} kind="playlist" title={playlist.name} subtitle={playlist.songs.length+' songs'} art={playlist.cover||playlist.songs[0]?.cover} action={()=>app.openRoute({kind:'playlist',id:playlist.id})}/>)}</TvShelf>}
      {view==='for-you'&&!!library.artists.length&&<TvShelf title="Your artists">{library.artists.slice(0,12).map(artist=><TvCard key={artist.id} id={artist.id} kind="artist" title={artist.name} art={artist.cover} action={()=>app.openRoute({kind:'catalog',type:'artist',id:artist.id})}/>)}</TvShelf>}
    </>}
    {view==='recent'&&(library.recent.length?songShelf('Recently played',library.recent):<div className="tv-home-empty"><h2>Your listening starts here</h2><button className="tv-button" onClick={()=>app.goTab('search')}>Find music</button></div>)}
  </section>;
}
