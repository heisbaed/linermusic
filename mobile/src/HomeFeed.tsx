import { useEffect, useRef, useState } from 'react';
import { useApp } from './AppContext';
import { Cover, Notice, SongRows } from './ui';
import { Icon } from './Icons';
import { useDiscovery } from './discovery';
import { useHomeCollections } from './useHomeCollections';
import { innertubeCatalog } from '@/shared/media/innertube/innertubeCatalog';
import { displaySongTitle } from './catalogQuality';
import { DailyMix } from './DailyMix';
import { DjCineLauncher } from './DjCine';
import type { Song } from './types';
import './home-feed.css';
export function rotateFeed<T>(items:T[],turn:number):T[]{if(!items.length)return [];const at=((turn%items.length)+items.length)%items.length;return [...items.slice(at),...items.slice(0,at)];}
export function HomeFeed(){
  const app=useApp(),library=app.account.library;
  const [view,setView]=useState<'for-you'|'discover'|'recent'>('for-you'),[edition,setEdition]=useState(0),[starting,setStarting]=useState(false);
  const collections=useHomeCollections(edition),releases=useDiscovery(app.tab==='home'&&!app.activeRoute&&!app.playerVisible&&collections.items.length>0);
  const pending=useRef<AbortController|null>(null);useEffect(()=>()=>pending.current?.abort(),[]);
  const owned=library.playlists.find(playlist=>playlist.songs.length>0&&!playlist.id.startsWith('daily-mix-')),collection=collections.items[edition%Math.max(1,collections.items.length)];
  const feature=collection?{id:collection.id,title:collection.title,subtitle:collection.author||'',cover:collection.cover?.url,kind:'catalog' as const}:view==='for-you'&&owned?{id:owned.id,title:owned.name,subtitle:owned.songs.length+' songs',cover:owned.cover||owned.songs[0]?.cover,kind:'owned' as const}:null;
  const recent=(app.online?library.recent:library.recent.filter(song=>app.downloads.some(item=>item.id===song.id))).slice(0,12);
  function openFeature(){if(feature)app.openRoute(feature.kind==='owned'?{kind:'playlist',id:feature.id}:{kind:'catalog',type:'playlist',id:feature.id});}
  async function playFeature(){
    if(!feature||starting)return;setStarting(true);const controller=new AbortController();pending.current?.abort();pending.current=controller;
    try{
      let songs=feature.kind==='owned'?owned!.songs:(await innertubeCatalog.getPlaylist(feature.id,controller.signal)).tracks.map(track=>({id:track.id,title:displaySongTitle(track.title,track.artists[0]?.name),artist:track.artists.map(artist=>artist.name).join(', '),artistId:track.artists[0]?.id,albumId:track.album?.id,cover:track.cover?.url,durationMs:track.durationMs}));
      if(!app.online)songs=songs.filter(song=>app.downloads.some(item=>item.id===song.id));
      if(!controller.signal.aborted){if(songs.length)app.playback.playAll(songs,false,feature.title);else app.toast('No playable songs are available in this playlist.');}
    }catch{if(!controller.signal.aborted)app.toast('Could not open this playlist. Try again.');}finally{if(pending.current===controller)setStarting(false);}
  }
  const songs=(title:string,items:Song[])=><section className="home-section"><div className="home-section-heading"><h2>{title}</h2></div><div className="home-rail">{items.map(song=><button className="home-record" key={song.id} onClick={()=>void app.playback.play(song,items,title)}><Cover song={song}/><strong>{displaySongTitle(song.title,song.artist)}</strong><small>{song.artist}</small></button>)}</div></section>;
  return <section className="screen home-feed home-studio">
    <div className="home-heading"><h1>Find your rhythm.</h1><button className="icon-action" aria-label="Refresh Home" disabled={collections.loading||!app.online} onClick={()=>setEdition(value=>value+1)}><Icon name="refresh" size={19}/></button></div>
    <div className="home-filters" aria-label="Home content">{(['for-you','discover','recent'] as const).map(value=><button key={value} aria-pressed={view===value} onClick={()=>setView(value)}>{value==='for-you'?'For you':value==='discover'?'Discover':'Recent'}</button>)}</div>
    <DjCineLauncher/>
    {!app.online&&<div className="home-offline"><span>Offline listening</span><button onClick={()=>app.openRoute({kind:'collection',collection:'downloads'})}>Open downloads</button></div>}
    {view==='recent'?(recent.length?<SongRows songs={recent} context="Recently played"/>:<Notice title="Your listening starts here" action={<button className="secondary-button" onClick={()=>app.goTab('search')}>Find music</button>}>Songs you play will appear here.</Notice>):<>
      {feature&&<article className="home-feature-stage"><button className="home-feature-image" onClick={openFeature} aria-label={`Open ${feature.title}`}><Cover large song={{title:feature.title,cover:feature.cover}}/></button><div className="home-feature-shade" aria-hidden="true"/><div className="home-feature-content"><span>{feature.kind==='owned'?'YOUR PLAYLIST':view==='discover'?'DISCOVER':'FOR YOU'}</span><button className="home-feature-title" onClick={openFeature}><h2>{feature.title}</h2></button><div><small>{feature.subtitle}</small><button className="home-feature-play" aria-label={`Play ${feature.title}`} disabled={starting} onClick={()=>void playFeature()}>{starting?<span className="spinner"/>:<Icon name="play" size={24}/>}</button></div></div></article>}
      {!feature&&collections.loading&&<div className="home-feature-loading" role="status"><span className="spinner"/>Finding your next sound…</div>}
      {!feature&&!collections.loading&&collections.error&&<Notice title="Recommendations could not load" action={<button className="text-button" onClick={()=>setEdition(value=>value+1)}>Retry</button>}>{collections.error}</Notice>}
      {view==='for-you'&&recent.length>0&&songs('Back in rotation',recent.slice(0,8))}
      {!!collections.items.length&&<section className="home-section"><div className="home-section-heading"><h2>{view==='discover'?'Find a new favorite':'Picked for your day'}</h2></div><div className="home-rail">{collections.items.filter(item=>item.id!==feature?.id).slice(0,8).map(item=><button className="home-record" key={item.id} onClick={()=>app.openRoute({kind:'catalog',type:'playlist',id:item.id})}><Cover song={{title:item.title,cover:item.cover?.url}}/><strong>{item.title}</strong><small>{item.author||'Playlist'}</small></button>)}</div></section>}
      {!!releases.items.length&&<section className="home-section"><div className="home-section-heading"><h2>New releases</h2></div><div className="home-rail">{releases.items.slice(0,8).map(album=><button className="home-record" key={album.id} onClick={()=>app.openRoute({kind:'catalog',type:'album',id:album.id})}><Cover song={{title:album.title,cover:album.cover?.url}}/><strong>{album.title}</strong><small>{album.artists.map(artist=>artist.name).join(', ')}</small></button>)}</div></section>}
      {view==='for-you'&&<DailyMix/>}
      {!!library.playlists.length&&<section className="home-section"><div className="home-section-heading"><h2>Your playlists</h2><button onClick={()=>app.openRoute({kind:'collection',collection:'playlists'})}>View all</button></div><div className="home-rail">{library.playlists.slice(0,8).map(playlist=><button className="home-record" key={playlist.id} onClick={()=>app.openRoute({kind:'playlist',id:playlist.id})}><Cover kind="playlist" song={{title:playlist.name,cover:playlist.cover||playlist.songs[0]?.cover}}/><strong>{playlist.name}</strong><small>{playlist.songs.length} songs</small></button>)}</div></section>}
    </>}
  </section>;
}
